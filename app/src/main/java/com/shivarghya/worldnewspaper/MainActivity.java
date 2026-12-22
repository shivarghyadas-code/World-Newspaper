package com.shivarghya.worldnewspaper;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.content.Intent;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * World Newspaper: The Telegraph, exactly as it was printed, page after page. Nothing else: no articles, no lists.
 * The app opens on today's front page; drag the page edge (or tap ▶) and the page curls over like paper.
 */
public class MainActivity extends Activity {

    private SharedPreferences pr;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root, bookBox;
    private TextView title, sub, pageLabel, progress;
    private PaperBook book;
    private boolean dark;
    private int TABLE, BAR, INK, SUB2;

    private Epaper.Edition edition;
    /** Which newspaper: "telegraph_in" (its printed e-paper) or any other paper from papers.json (a replica). */
    private String paperId = "telegraph_in";
    private JSONArray catalog = new JSONArray();
    private static final String TELEGRAPH = "telegraph_in";
    private static final int SAVE_PDF = 7;
    private Epaper.Issue issue;
    private String wantDay;            // null = the newest paper
    private int openSeq;               // a newer "open" makes older loads stop
    private final ExecutorService decode = Executors.newFixedThreadPool(2);
    private ExecutorService download = Executors.newFixedThreadPool(3);

    /** Decoded pages kept ready (the pages around the one being read). */
    private final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(
            (int) Math.min(Runtime.getRuntime().maxMemory() / 3, 160L * 1024 * 1024)) {
        @Override
        protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Motion.init(this);
        pr = getSharedPreferences("paper", MODE_PRIVATE);
        PaperBook.sound = pr.getBoolean("sound", true);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);   // the volume keys set the page-turn sound
        catalog = loadCatalog();
        paperId = pr.getString("paper", TELEGRAPH);
        if (paper(paperId) == null) paperId = TELEGRAPH;
        edition = currentEdition();
        root = new FrameLayout(this);
        setContentView(root);
        build();
        showStart();
    }

    /** Nothing is brought in or saved until a newspaper is chosen: the app opens on the menu of papers. */
    private void showStart() {
        issue = null;
        book = null;
        bookBox.removeAllViews();
        title.setText("World Newspaper");
        sub.setText("Choose a newspaper");
        pageLabel.setText("");
        progress.setText("");
        TextView t = text("\uD83D\uDDDE\uFE0F\n\nChoose a newspaper from the \u2630 menu.\n\nNothing is downloaded or saved until you tap a paper.\n"
                + "Papers you have opened are kept in \uD83D\uDCDA My papers.", 16, 0xEEFFFFFF, false);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(dp(24), 0, dp(24), 0);
        t.setOnClickListener(v -> openMenu(menuBtn));
        bookBox.addView(t, new FrameLayout.LayoutParams(-1, -1));
        root.post(() -> openMenu(menuBtn));
    }

    // ------------------------------------------------------------------ the look

    private boolean wantDark() {
        String t = pr.getString("theme", "system");
        if (t.equals("dark")) return true;
        if (t.equals("light")) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void build() {
        dark = wantDark();
        TABLE = dark ? 0xFF0E0E0D : 0xFF57524A;       // the table the newspaper lies on
        BAR = dark ? 0xE61C1B19 : 0xF2FBF7EC;
        INK = dark ? 0xFFEAE5D8 : 0xFF1A1A1A;
        SUB2 = dark ? 0xFFA8A296 : 0xFF5B5549;
        if (fullLayer != null || zoomLayer != null) { fullLayer = null; fullClosed = null; zoomLayer = null; bars(true); }
        Window w = getWindow();
        w.setStatusBarColor(TABLE);
        w.setNavigationBarColor(TABLE);
        root.removeAllViews();
        root.setBackgroundColor(TABLE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // top bar: the paper's name and date; sections, calendar, settings
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(round(BAR, 22));
        bar.setElevation(dp(3));
        bar.setPadding(dp(14), dp(6), dp(6), dp(6));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        title = text(paperName(), 20, INK, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        sub = text("", 12.5f, SUB2, false);
        titles.addView(title);
        titles.addView(sub);
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        menuBtn = glyphButton("\u2630", "Menu: newspapers", this::openMenu);
        bar.addView(menuBtn, 0);
        bar.setPadding(dp(4), dp(6), dp(6), dp(6));
        bar.addView(glyphButton("\uD83D\uDCDA", "My papers", this::showLibrary));
        bar.addView(glyphButton("\uD83D\uDCD1", "Sections", this::showSections));
        bar.addView(imgButton(R.drawable.ic_btn_calendar, "Choose a date", this::pickDate));
        bar.addView(imgButton(R.drawable.ic_btn_settings, "Settings", this::showSettings));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(dp(10), dp(8), dp(10), dp(4));
        col.addView(bar, blp);

        bookBox = new FrameLayout(this);
        col.addView(bookBox, new LinearLayout.LayoutParams(-1, 0, 1));

        // bottom: ◀ page 3 of 68 · Nation ▶
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(dp(10), 0, dp(10), dp(8));
        TextView prev = roundBtn("\u25C0");
        prev.setOnClickListener(v -> { if (book != null) book.turn(-1); });
        TextView next = roundBtn("\u25B6");
        next.setOnClickListener(v -> { if (book != null) book.turn(1); });
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        pageLabel = text("", 14, 0xFFFFFFFF, true);
        pageLabel.setGravity(Gravity.CENTER);
        progress = text("", 11.5f, 0xCCFFFFFF, false);
        progress.setGravity(Gravity.CENTER);
        mid.addView(pageLabel);
        mid.addView(progress);
        foot.addView(prev, new LinearLayout.LayoutParams(dp(46), dp(46)));
        foot.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(next, new LinearLayout.LayoutParams(dp(46), dp(46)));
        col.addView(foot);
        fitTablet();
    }

    /** On a wide tablet the bars stay a comfortable width; the newspaper itself uses the whole table. */
    private void fitTablet() {
        int w = getResources().getConfiguration().screenWidthDp;
        int side = w >= 600 ? 12 : 0;
        root.setPadding(dp(side), 0, dp(side), 0);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        fitTablet();
        if (pr.getString("theme", "system").equals("system") && wantDark() != dark) {
            build();
            if (issue != null) showIssue(issue, book != null ? book.page() : 0, openSeq);
            else showStart();
            return;
        }
        if (book != null) book.refit();
    }

    // ------------------------------------------------------------------ opening a day's paper

    /** Opens the paper of a day (null = the newest one). The front page comes first; the rest arrive behind it. */
    private void open(String day) {
        int seq = ++openSeq;
        Replica.cancel(root);
        wantDay = day;
        issue = null;
        bookBox.removeAllViews();
        book = null;
        pageLabel.setText("");
        sub.setText(edition.name + " edition");
        progress.setText("Bringing in the newspaper\u2026");
        TextView wait = text("\uD83D\uDDDE\uFE0F\n\nBringing in " + paperName() + "\u2026", 16, 0xEEFFFFFF, false);
        waitText = wait;
        wait.setGravity(Gravity.CENTER);
        bookBox.addView(wait, new FrameLayout.LayoutParams(-1, -1));
        download.shutdownNow();
        download = Executors.newFixedThreadPool(3);
        new Thread(() -> {
            Epaper.Issue is = null;
            String err = null;
            String d = day;
            try {
                if (d == null) d = Epaper.latestDay(edition);
                is = Epaper.issue(this, edition, d);
            } catch (IOException e) {
                if (edition.replica() && Epaper.NOT_MADE.equals(e.getMessage())) {
                    String dd = d;
                    if (dd != null && dd.equals(Epaper.today())) {
                        h.post(() -> { if (seq == openSeq) makeReplica(dd, seq); });
                        return;
                    }
                    err = "A replica is made on the day itself. " + pretty(dd) + " was not opened then, so there is no replica of it.";
                }
                // offline: the newest paper already on the tablet
                if (day == null && err == null) {
                    String saved = newestSaved();
                    if (saved != null) {
                        try {
                            is = Epaper.issue(this, edition, saved);
                        } catch (IOException ignored) {
                            // nothing saved
                        }
                    }
                }
                if (is == null && err == null) err = e.getMessage();
            }
            Epaper.Issue got = is;
            String why = err;
            h.post(() -> {
                if (seq != openSeq) return;
                if (got == null) showError(why);
                else showIssue(got, pr.getInt("read_" + edition.id + "_" + got.day, 0), seq);
            });
        }).start();
    }

    private TextView waitText;

    /** The paper's website is read in a hidden browser and set as printed pages (see Replica and replica.js). */
    private void makeReplica(String day, int seq) {
        JSONObject p = paper(paperId);
        if (p == null) return;
        try {
            p.put("country", Papers_countryName(p.optString("cc")));
        } catch (org.json.JSONException ignored) {
            // without the country
        }
        progress.setText("Making today's replica\u2026");
        if (waitText != null) waitText.setText("\uD83D\uDDDE\uFE0F\n\nMaking today's " + paperName()
                + "\nfrom its website\u2026\n\n(the first time takes a minute or two)");
        Replica.make(this, root, edition, p, day, new Replica.Done() {
            @Override
            public void progress(String text, int percent) {
                if (seq != openSeq) return;
                progress.setText(text);
                if (waitText != null) waitText.setText("\uD83D\uDDDE\uFE0F\n\nMaking today's " + paperName() + "\n\n" + text + "\n" + percent + "%");
            }

            @Override
            public void ready(Epaper.Issue is) {
                if (seq != openSeq) return;
                showIssue(is, 0, seq);
            }

            @Override
            public void failed(String why) {
                if (seq != openSeq) return;
                showError(why);
            }
        });
    }

    private static String Papers_countryName(String cc) {
        return cc == null || cc.isEmpty() ? "" : new Locale("", cc).getDisplayCountry(Locale.ENGLISH);
    }

    // ================================================================== glass pop-ups that pour out like the macOS Genie

    private FrameLayout popLayer;
    private View popCard;
    private float[] popFrom;

    /** Where a button is on the screen (its middle, in the root's coordinates): pop-ups pour out of it and back in. */
    private float[] centreOf(View anchor) {
        if (anchor == null) return new float[]{root.getWidth() / 2f, dp(40)};
        int[] a = new int[2], r = new int[2];
        anchor.getLocationInWindow(a);
        root.getLocationInWindow(r);
        return new float[]{a[0] - r[0] + anchor.getWidth() / 2f, a[1] - r[1] + anchor.getHeight() / 2f};
    }

    /** A glass card with a title and ✕ that pours out of the button that was tapped. */
    private void pop(View anchor, String heading, View body, int maxWidthDp) {
        if (popLayer != null) { removePopNow(); }
        popFrom = centreOf(anchor);
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(dark ? 0x66000000 : 0x44000000);
        layer.setClickable(true);
        layer.setOnClickListener(v -> closePop(null));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setBackground(round(dark ? 0xF21F1E1B : 0xF7FBF7EC, 26));
        card.setElevation(dp(16));
        card.setPadding(dp(6), dp(6), dp(6), dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(14), dp(6), dp(4), dp(4));
        TextView t = text(heading, 19, INK, true);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = text("\u2715", 17, SUB2, false);
        x.setGravity(Gravity.CENTER);
        x.setOnClickListener(v -> closePop(null));
        head.addView(x, new LinearLayout.LayoutParams(dp(44), dp(44)));
        card.addView(head);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(body);
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        int w = Math.min(root.getWidth() - dp(24), dp(maxWidthDp));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        lp.topMargin = dp(62);
        lp.bottomMargin = dp(24);
        layer.addView(card, lp);
        // the card is never taller than the screen
        card.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            int max = root.getHeight() - dp(62) - dp(24);
            if (b - tp > max) {
                LinearLayout.LayoutParams sl = (LinearLayout.LayoutParams) sv.getLayoutParams();
                if (sl.height != max - head.getHeight() - dp(18)) {
                    sl.height = max - head.getHeight() - dp(18);
                    sv.setLayoutParams(sl);
                }
            }
        });
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        popLayer = layer;
        popCard = card;
        layer.setAlpha(0f);
        layer.animate().alpha(1f).setDuration(Motion.ms(220)).start();
        Genie.open(layer, card, popFrom[0], popFrom[1], null);
    }

    /** The card pours back into its button; then {@code after} runs. */
    private void closePop(Runnable after) {
        if (popLayer == null) {
            if (after != null) after.run();
            return;
        }
        FrameLayout layer = popLayer;
        View card = popCard;
        float[] to = popFrom;
        popLayer = null;
        popCard = null;
        layer.setClickable(false);
        layer.animate().alpha(0f).setStartDelay(Motion.ms(260)).setDuration(Motion.ms(240)).start();
        Genie.close(layer, card, to[0], to[1], () -> {
            root.removeView(layer);
            if (after != null) after.run();
        });
    }

    private void removePopNow() {
        if (popLayer != null) root.removeView(popLayer);
        popLayer = null;
        popCard = null;
    }

    @Override
    public void onBackPressed() {
        if (zoomLayer != null) {
            root.removeView(zoomLayer);
            zoomLayer = null;
            return;
        }
        if (fullLayer != null) {
            closeFull();
            return;
        }
        if (drawerLayer != null) {
            closeMenu(null);
            return;
        }
        if (popLayer != null) {
            closePop(null);
            return;
        }
        super.onBackPressed();
    }

    /** One line in a pop-up: a label on the left, a note on the right. */
    private View popRow(String label, String note, boolean on, Runnable tap) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080),
                on ? round(dark ? 0x22FFFFFF : 0x14000000, 14) : null, round(0xFFFFFFFF, 14)));
        TextView l = text(label, 15.5f, INK, on);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        if (note != null && !note.isEmpty()) {
            TextView n = text(note, 13, SUB2, false);
            n.setPadding(dp(10), 0, 0, 0);
            row.addView(n);
        }
        if (tap != null) row.setOnClickListener(v -> tap.run());
        return row;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(4), 0, dp(4), 0);
        return c;
    }

    private interface Pick { void picked(int which); }

    /** A pop-up list to choose one from; it pours back into its button before the choice is used. */
    private void popChoice(View anchor, String heading, String[] names, int selected, Pick pick) {
        LinearLayout c = column();
        for (int i = 0; i < names.length; i++) {
            int k = i;
            c.addView(popRow(names[i], i == selected ? "\u2713" : "", i == selected, () -> closePop(() -> pick.picked(k))));
        }
        pop(anchor, heading, c, 460);
    }

    private void popConfirm(View anchor, String message, String yes, Runnable ok) {
        LinearLayout c = column();
        TextView m = text(message, 15, INK, false);
        m.setPadding(dp(16), dp(4), dp(16), dp(14));
        m.setLineSpacing(0, 1.25f);
        c.addView(m);
        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(dp(12), 0, dp(12), 0);
        TextView no = pill("Cancel", false);
        no.setOnClickListener(v -> closePop(null));
        TextView go = pill(yes, true);
        go.setOnClickListener(v -> closePop(ok));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, dp(46), 1);
        a.setMargins(dp(4), 0, dp(4), 0);
        btns.addView(no, a);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, dp(46), 1);
        b.setMargins(dp(4), 0, dp(4), 0);
        btns.addView(go, b);
        c.addView(btns);
        pop(anchor, "World Newspaper", c, 420);
    }

    private TextView pill(String s, boolean filled) {
        TextView t = text(s, 15, filled ? 0xFFFFFFFF : INK, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF),
                round(filled ? 0xFF1E3A8A : (dark ? 0x22FFFFFF : 0x14000000), 16), null));
        return t;
    }

    // ================================================================== ☰ the menu (slides in from the left, like Knowledge News)

    private FrameLayout drawerLayer;
    private View menuBtn;

    private void openMenu(View anchor) {
        if (drawerLayer != null) return;
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(dark ? 0x77000000 : 0x55000000);
        layer.setClickable(true);
        layer.setOnClickListener(v -> closeMenu(null));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0xF51C1B19 : 0xF7FBF7EC);
        float r = dp(26);
        g.setCornerRadii(new float[]{0, 0, r, r, r, r, 0, 0});
        panel.setBackground(g);
        panel.setElevation(dp(18));
        panel.setPadding(dp(8), dp(18), dp(8), dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(12), 0, 0, dp(8));
        TextView t = text("World Newspaper", 21, INK, true);
        t.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = text("\u2715", 17, SUB2, false);
        x.setGravity(Gravity.CENTER);
        x.setOnClickListener(v -> closeMenu(null));
        head.addView(x, new LinearLayout.LayoutParams(dp(44), dp(44)));
        panel.addView(head);

        LinearLayout list = column();
        list.addView(menuItem("\uD83D\uDCDA  My papers", 0xFF0F766E, false, () -> closeMenu(() -> showLibrary(menuBtn))));
        list.addView(menuHead("PRINTED E-PAPER"));
        list.addView(menuItem("\uD83C\uDDEE\uD83C\uDDF3  The Telegraph", 0xFF0F172A, issue != null && TELEGRAPH.equals(paperId), () -> closeMenu(() -> choosePaper(TELEGRAPH))));
        String lastCc = "";
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject p = catalog.optJSONObject(i);
            if (p == null || TELEGRAPH.equals(p.optString("id"))) continue;
            String cc = p.optString("cc");
            if (!cc.equals(lastCc)) {
                lastCc = cc;
                list.addView(menuHead(flag(cc) + "  " + Papers_countryName(cc).toUpperCase(Locale.ENGLISH) + "  \u2022  REPLICA"));
            }
            String id = p.optString("id");
            int color;
            try {
                color = android.graphics.Color.parseColor(p.optString("color", "#475569"));
            } catch (IllegalArgumentException e) {
                color = 0xFF475569;
            }
            list.addView(menuItem(p.optString("name"), color, issue != null && id.equals(paperId), () -> closeMenu(() -> choosePaper(id))));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        int w = Math.min(Math.round(root.getWidth() * 0.86f), dp(360));
        layer.addView(panel, new FrameLayout.LayoutParams(w, -1, Gravity.START));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        drawerLayer = layer;
        // slides in, and the items glide in after it one by one
        layer.setAlpha(0f);
        layer.animate().alpha(1f).setDuration(Motion.ms(200)).start();
        panel.setTranslationX(-w);
        panel.animate().translationX(0).setDuration(Motion.ms(300)).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        for (int i = 0; i < Math.min(list.getChildCount(), 18); i++) {
            View v = list.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationX(-dp(40));
            v.animate().alpha(1f).translationX(0).setStartDelay(Motion.ms(120 + 22L * i)).setDuration(Motion.ms(260)).start();
        }
        // the open paper is in view
        sv.post(() -> {
            for (int i = 0; i < list.getChildCount(); i++) {
                View v = list.getChildAt(i);
                if (Boolean.TRUE.equals(v.getTag())) { sv.scrollTo(0, Math.max(0, v.getTop() - sv.getHeight() / 3)); break; }
            }
        });
    }

    private void closeMenu(Runnable after) {
        FrameLayout layer = drawerLayer;
        if (layer == null) {
            if (after != null) after.run();
            return;
        }
        drawerLayer = null;
        View panel = layer.getChildAt(0);
        layer.animate().alpha(0f).setDuration(Motion.ms(220)).start();
        panel.animate().translationX(-panel.getWidth()).setDuration(Motion.ms(240)).withEndAction(() -> {
            root.removeView(layer);
            if (after != null) after.run();
        }).start();
    }

    private TextView menuHead(String s) {
        TextView h = text(s, 11.5f, SUB2, true);
        h.setLetterSpacing(0.06f);
        h.setPadding(dp(14), dp(16), dp(14), dp(6));
        return h;
    }

    /** A menu entry: a coloured mark, the paper's name; the open paper is filled with its colour. */
    private View menuItem(String label, int color, boolean on, Runnable tap) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setTag(on);
        View dot = new View(this);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(on ? 0xFFFFFFFF : color);
        dot.setBackground(d);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(10), dp(10));
        dl.setMargins(0, 0, dp(12), 0);
        row.addView(dot, dl);
        TextView l = text(label, 15.5f, on ? 0xFFFFFFFF : INK, on);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080),
                on ? round((color & 0x00FFFFFF) | 0xE6000000, 16) : null, round(0xFFFFFFFF, 16)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(1), 0, dp(1));
        row.setLayoutParams(lp);
        row.setOnClickListener(v -> tap.run());
        return row;
    }


    // ================================================================== 📰 the newspapers

    /** 📰 Every newspaper: The Telegraph (its printed e-paper) first, then the replicas, grouped by country. */
    private void pickPaper(View anchor) {
        LinearLayout c = column();
        c.addView(popRow("\uD83C\uDDEE\uD83C\uDDF3  The Telegraph", "printed e-paper", TELEGRAPH.equals(paperId), () -> closePop(() -> choosePaper(TELEGRAPH))));
        String lastCc = "";
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject p = catalog.optJSONObject(i);
            if (p == null || TELEGRAPH.equals(p.optString("id"))) continue;
            String cc = p.optString("cc");
            if (!cc.equals(lastCc)) {
                lastCc = cc;
                TextView h = text(flag(cc) + "  " + Papers_countryName(cc).toUpperCase(Locale.ENGLISH), 12, SUB2, true);
                h.setPadding(dp(16), dp(14), dp(16), dp(4));
                c.addView(h);
            }
            String id = p.optString("id");
            c.addView(popRow(p.optString("name"), "replica", id.equals(paperId), () -> closePop(() -> choosePaper(id))));
        }
        pop(anchor, "Newspapers", c, 480);
    }

    private void choosePaper(String id) {
        paperId = id;
        pr.edit().putString("paper", paperId).apply();
        edition = currentEdition();
        title.setText(paperName());
        mem.evictAll();
        open(null);
    }

    // ================================================================== 📚 my papers: every paper kept on the tablet

    private void showLibrary(View anchor) {
        File rootDir = new File(getFilesDir(), "paper");
        List<String[]> shelf = new ArrayList<>();      // {editionId, day}
        File[] eds = rootDir.listFiles();
        if (eds != null) {
            for (File ed : eds) {
                File[] days = ed.listFiles();
                if (days == null) continue;
                for (File d : days) if (new File(d, "pages.txt").exists()) shelf.add(new String[]{ed.getName(), d.getName()});
            }
        }
        shelf.sort((a, b) -> b[1].compareTo(a[1]) != 0 ? b[1].compareTo(a[1]) : a[0].compareTo(b[0]));
        LinearLayout c = column();
        int nStories = Stories.all(this).size();
        c.addView(popRow("\u2702  Saved stories", nStories == 0 ? "none yet" : nStories + (nStories == 1 ? " story" : " stories"), false,
                () -> closePop(() -> showStories(anchor))));
        if (shelf.isEmpty()) {
            TextView none = text("No papers are kept on the tablet yet.\n\nOpen a newspaper and it is kept here.", 15, SUB2, false);
            none.setPadding(dp(16), dp(10), dp(16), dp(16));
            c.addView(none);
            pop(anchor, "\uD83D\uDCDA My papers", c, 460);
            return;
        }
        int cardW = Math.min(root.getWidth() - dp(24), dp(900));
        int per = Math.max(2, (cardW - dp(20)) / dp(170));
        int coverW = (cardW - dp(20)) / per - dp(12);
        String lastDay = "";
        LinearLayout row = null;
        int inRow = 0;
        for (String[] s : shelf) {
            if (!s[1].equals(lastDay)) {
                lastDay = s[1];
                TextView h = text(pretty(s[1]), 13.5f, SUB2, true);
                h.setPadding(dp(12), dp(14), dp(12), dp(6));
                c.addView(h);
                row = null;
            }
            if (row == null || inRow == per) {
                row = new LinearLayout(this);
                c.addView(row);
                inRow = 0;
            }
            row.addView(cover(s[0], s[1], coverW), new LinearLayout.LayoutParams(coverW + dp(12), -2));
            inRow++;
        }
        TextView note = text("Tap a paper to read it. Hold it to delete it from the tablet.", 12.5f, SUB2, false);
        note.setPadding(dp(12), dp(14), dp(12), dp(4));
        c.addView(note);
        pop(anchor, "\uD83D\uDCDA My papers  (" + shelf.size() + ")", c, 900);
    }

    /** One paper on the shelf: its front page, its name and how many pages. */
    private View cover(String edId, String day, int coverW) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(6), dp(4), dp(6), dp(10));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(dark ? 0xFF2A2925 : 0xFFF4F1EA);
        iv.setElevation(dp(3));
        int coverH = Math.round(coverW * 2513f / 1625f);
        box.addView(iv, new LinearLayout.LayoutParams(coverW, coverH));
        boolean replica = edId.startsWith("r_");
        String name;
        if (replica) {
            JSONObject p = paper(edId.substring(2));
            name = p == null ? edId.substring(2) : p.optString("name");
        } else {
            name = "The Telegraph \u2022 " + Epaper.edition(edId).name;
        }
        TextView n = text(name, 13, INK, true);
        n.setMaxLines(2);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
        File dir = new File(new File(new File(getFilesDir(), "paper"), edId), day);
        int pages = 0;
        try {
            for (String l : new String(java.nio.file.Files.readAllBytes(new File(dir, "pages.txt").toPath()), "UTF-8").split("\n")) if (!l.trim().isEmpty()) pages++;
        } catch (IOException ignored) {
            // unknown
        }
        box.addView(text((replica ? "Replica" : "Printed e-paper") + " \u2022 " + pages + " pages", 11.5f, SUB2, false));
        File front = new File(dir, "1.img");
        decode.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(front.getPath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= coverW) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap b = BitmapFactory.decodeFile(front.getPath(), o);
            if (b != null) h.post(() -> iv.setImageBitmap(b));
        });
        box.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), null, round(0xFFFFFFFF, 12)));
        box.setOnClickListener(v -> closePop(() -> openSaved(edId, day)));
        box.setOnLongClickListener(v -> {
            closePop(() -> popConfirm(null, "Delete " + name + " of " + pretty(day) + " from the tablet?", "Delete", () -> {
                File[] k = dir.listFiles();
                if (k != null) for (File x : k) //noinspection ResultOfMethodCallIgnored
                    x.delete();
                //noinspection ResultOfMethodCallIgnored
                dir.delete();
                mem.evictAll();
                Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
            }));
            return true;
        });
        return box;
    }

    /** Opens a paper from the shelf: its newspaper (and edition) and its day. */
    private void openSaved(String edId, String day) {
        if (edId.startsWith("r_")) {
            paperId = edId.substring(2);
        } else {
            paperId = TELEGRAPH;
            pr.edit().putString("edition", edId).apply();
        }
        pr.edit().putString("paper", paperId).apply();
        edition = currentEdition();
        title.setText(paperName());
        mem.evictAll();
        open(day);
    }

    // ------------------------------------------------------------------ the newspapers

    private JSONArray loadCatalog() {
        try (java.io.InputStream in = getAssets().open("papers.json")) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return new JSONArray(o.toString("UTF-8"));
        } catch (IOException | org.json.JSONException e) {
            return new JSONArray();
        }
    }

    private JSONObject paper(String id) {
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject p = catalog.optJSONObject(i);
            if (p != null && id.equals(p.optString("id"))) return p;
        }
        return null;
    }

    private String paperName() {
        if (TELEGRAPH.equals(paperId)) return "The Telegraph";
        JSONObject p = paper(paperId);
        return p == null ? "Newspaper" : p.optString("name");
    }

    private Epaper.Edition currentEdition() {
        if (TELEGRAPH.equals(paperId)) return Epaper.edition(pr.getString("edition", "calcutta"));
        return Epaper.replica(paperId, paperName());
    }

    private static String flag(String cc) {
        if (cc == null || cc.length() != 2) return "\uD83D\uDCF0";
        int a = 0x1F1E6 + (Character.toUpperCase(cc.charAt(0)) - 'A');
        int b = 0x1F1E6 + (Character.toUpperCase(cc.charAt(1)) - 'A');
        return new String(Character.toChars(a)) + new String(Character.toChars(b));
    }

    // ------------------------------------------------------------------ 📄 the paper as a PDF

    private void askPdf() {
        if (issue == null) {
            Toast.makeText(this, "Open a paper first", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = paperName().replaceAll("[^A-Za-z0-9 ]", "").trim().replace(' ', '-') + "-" + issue.day + ".pdf";
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf").putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(i, SAVE_PDF);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "No place to save files on this tablet", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != SAVE_PDF || res != RESULT_OK || data == null || data.getData() == null || issue == null) return;
        Uri uri = data.getData();
        Epaper.Issue is = issue;
        Toast.makeText(this, "Making the PDF\u2026", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            PdfDocument doc = new PdfDocument();
            try {
                int n = 0;
                for (Epaper.Page p : is.pages) {
                    n++;
                    int k = n;
                    h.post(() -> progress.setText("Making the PDF \u2022 page " + k + " of " + is.pages.size()));
                    File f = Epaper.pageFile(this, is, p);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getPath(), o);
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = o.outWidth > 2600 ? 2 : 1;
                    Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
                    if (b == null) continue;
                    // a page of the PDF has the page's own shape; 1 point = 1/72 inch, a newspaper page ~ 33 cm wide
                    int pw = 936, ph = Math.round(936f * b.getHeight() / b.getWidth());
                    PdfDocument.Page pg = doc.startPage(new PdfDocument.PageInfo.Builder(pw, ph, n).create());
                    android.graphics.Canvas c = pg.getCanvas();
                    c.drawBitmap(b, null, new android.graphics.Rect(0, 0, pw, ph), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                    doc.finishPage(pg);
                    b.recycle();
                }
                try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException("could not open the file");
                    doc.writeTo(out);
                }
                msg = "PDF saved: " + is.pages.size() + " pages";
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                msg = "Could not make the PDF: " + e.getMessage();
            } finally {
                doc.close();
            }
            String m = msg;
            h.post(() -> {
                progress.setText("");
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private String newestSaved() {
        File dir = new File(new File(getFilesDir(), "paper"), edition.id);
        String[] days = dir.list();
        if (days == null || days.length == 0) return null;
        java.util.Arrays.sort(days);
        return days[days.length - 1];
    }

    private void showError(String why) {
        bookBox.removeAllViews();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        TextView t = text("Could not bring in the newspaper.\n" + (why == null ? "" : why)
                + "\n\nCheck the internet and try again.", 15.5f, 0xEEFFFFFF, false);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        TextView again = text("Try again", 15, 0xFFFFFFFF, true);
        again.setPadding(dp(22), dp(10), dp(22), dp(10));
        again.setBackground(round(0x33FFFFFF, 22));
        again.setOnClickListener(v -> open(wantDay));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, dp(18), 0, 0);
        box.addView(again, lp);
        bookBox.addView(box, new FrameLayout.LayoutParams(-1, -1));
        progress.setText("");
    }

    private void showIssue(Epaper.Issue is, int startPage, int seq) {
        issue = is;
        sub.setText(edition.name + " \u2022 " + pretty(is.day));
        bookBox.removeAllViews();
        int start = Math.max(0, Math.min(is.pages.size() - 1, startPage));
        book = new PaperBook(this, new PaperBook.Host() {
            @Override
            public void load(int i, ZoomPage into) { loadPage(is, i, into, seq); }

            @Override
            public void moved(int page, boolean spread) { pageMoved(is, page, spread); }

            @Override
            public void maximize(int page) { showMax(is, page); }

            @Override
            public void doubleTap(int page, ZoomPage view, float fx, float fy) { storyTap(is, page, view, fx, fy); }
        }, is.pages.size(), start, 1625f / 2513f, dark);
        bookBox.addView(book, new FrameLayout.LayoutParams(-1, -1));
        bringAll(is, seq);
    }

    private void pageMoved(Epaper.Issue is, int page, boolean spread) {
        int n = is.pages.size();
        String sec = sectionOf(is, page);
        String label = spread && page + 1 < n ? "Pages " + (page + 1) + "\u2013" + (page + 2) + " of " + n
                : "Page " + (page + 1) + " of " + n;
        pageLabel.setText(sec.isEmpty() ? label : label + "  \u2022  " + sec);
        pr.edit().putInt("read_" + is.edition.id + "_" + is.day, page).apply();
        // get the next pages ready
        for (int k = 1; k <= 3; k++) if (page + k < n) warm(is, page + k);
        if (page > 0) warm(is, page - 1);
    }

    /** The section a page belongs to: the last section that starts on or before it. */
    private static String sectionOf(Epaper.Issue is, int index) {
        String s = "";
        for (Map.Entry<String, Integer> e : is.sections().entrySet()) if (e.getValue() - 1 <= index) s = e.getKey();
        return s;
    }

    /** Brings every page of the day onto the tablet, from the page being read onwards, so the paper reads without waiting. */
    private void bringAll(Epaper.Issue is, int seq) {
        List<Epaper.Page> todo = new ArrayList<>();
        for (Epaper.Page p : is.pages) if (!Epaper.have(this, is, p)) todo.add(p);
        if (todo.isEmpty()) {
            progress.setText("The whole paper is on the tablet");
            h.postDelayed(() -> { if (seq == openSeq) progress.setText(""); }, 3000);
            return;
        }
        AtomicInteger done = new AtomicInteger(is.pages.size() - todo.size());
        int total = is.pages.size();
        progress.setText("Bringing in the paper " + done.get() + " of " + total);
        ExecutorService ex = download;
        for (Epaper.Page p : todo) {
            ex.execute(() -> {
                if (seq != openSeq) return;
                try {
                    Epaper.pageFile(this, is, p);
                } catch (IOException ignored) {
                    // tried again when the page is opened
                }
                int d = done.incrementAndGet();
                h.post(() -> {
                    if (seq != openSeq) return;
                    progress.setText(d >= total ? "The whole paper is on the tablet" : "Bringing in the paper " + d + " of " + total);
                    if (d >= total) h.postDelayed(() -> { if (seq == openSeq) progress.setText(""); }, 3000);
                });
            });
        }
        Epaper.cleanup(this, pr.getInt("keep_days", 14));
    }

    private String key(Epaper.Issue is, int i) {
        return is.edition.id + "/" + is.day + "/" + i;
    }

    /** Puts page i into the view: at once when it is ready, otherwise as soon as it has arrived. */
    private void loadPage(Epaper.Issue is, int i, ZoomPage into, int seq) {
        applyMarks(is, i, into);
        Bitmap b = mem.get(key(is, i));
        if (b != null && !b.isRecycled()) {
            into.setBitmap(b);
            return;
        }
        decode.execute(() -> {
            Bitmap got = decodePage(is, i);
            h.post(() -> {
                if (seq != openSeq) return;
                if (got != null) into.setBitmap(got);
                else into.setNote("Page " + (i + 1) + " could not be brought in. Check the internet.");
            });
        });
    }

    private void warm(Epaper.Issue is, int i) {
        if (mem.get(key(is, i)) != null) return;
        decode.execute(() -> decodePage(is, i));
    }

    private Bitmap decodePage(Epaper.Issue is, int i) {
        Bitmap b = mem.get(key(is, i));
        if (b != null) return b;
        try {
            File f = Epaper.pageFile(this, is, is.pages.get(i));
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (o.outHeight / (sample * 2) >= 2400) sample *= 2;      // full detail for reading the small print
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b != null) mem.put(key(is, i), b);
            return b;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ sections, date, settings

    private void showSections(View anchor) {
        if (issue == null || book == null) return;
        Map<String, Integer> secs = issue.sections();
        LinearLayout c = column();
        if (secs.isEmpty() || !secs.containsValue(1)) c.addView(popRow("Front page", "page 1", false, () -> closePop(() -> book.jump(0))));
        int now = book.page();
        for (Map.Entry<String, Integer> e : secs.entrySet()) {
            int pg = e.getValue();
            c.addView(popRow(e.getKey(), "page " + pg, sectionOf(issue, now).equals(e.getKey()), () -> closePop(() -> book.jump(pg - 1))));
        }
        pop(anchor, "Sections", c, 420);
    }

    private void pickDate(View anchor) {
        Calendar cal = Calendar.getInstance();
        if (issue != null) {
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(issue.day);
                if (d != null) cal.setTime(d);
            } catch (java.text.ParseException ignored) {
                // today
            }
        }
        LinearLayout c = column();
        android.widget.DatePicker dp = new android.widget.DatePicker(this);
        dp.setMaxDate(System.currentTimeMillis());
        dp.updateDate(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        c.addView(dp, new LinearLayout.LayoutParams(-2, -2));
        ((LinearLayout.LayoutParams) dp.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;
        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(dp(12), dp(6), dp(12), 0);
        TextView today = pill("Today's paper", false);
        today.setOnClickListener(v -> closePop(() -> open(null)));
        TextView go = pill("Open that day", true);
        go.setOnClickListener(v -> {
            String day = String.format(Locale.US, "%04d-%02d-%02d", dp.getYear(), dp.getMonth() + 1, dp.getDayOfMonth());
            closePop(() -> open(day));
        });
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, dp(46), 1);
        a.setMargins(dp(4), 0, dp(4), 0);
        btns.addView(today, a);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, dp(46), 1);
        b.setMargins(dp(4), 0, dp(4), 0);
        btns.addView(go, b);
        c.addView(btns);
        pop(anchor, "\uD83D\uDCC5 Choose a date", c, 420);
    }

    private void showSettings(View anchor) {
        String[] themes = {"system", "light", "dark"};
        String[] themeNames = {"Same as the tablet", "Light", "Dark"};
        int[] keeps = {7, 14, 30, 0};
        String[] keepNames = {"7 days", "14 days", "30 days", "Always"};
        String theme = pr.getString("theme", "system");
        int keep = pr.getInt("keep_days", 14);
        LinearLayout c = column();
        if (edition.replica()) {
            c.addView(popRow("\uD83D\uDD04  Make today's replica again", "newest news", false, () -> closePop(() -> {
                if (issue != null) deleteDay(issue);
                mem.evictAll();
                open(null);
            })));
        } else {
            c.addView(popRow("\uD83D\uDDDE\uFE0F  Edition", edition.name, false, () -> closePop(() -> {
                String[] eds = Epaper.editionNames().toArray(new String[0]);
                popChoice(anchor, "Edition", eds, java.util.Arrays.asList(Epaper.EDITIONS).indexOf(edition), k -> {
                    pr.edit().putString("edition", Epaper.EDITIONS[k].id).apply();
                    edition = currentEdition();
                    mem.evictAll();
                    open(null);
                });
            })));
        }
        c.addView(popRow("\uD83D\uDCC4  Save this paper as PDF", "", false, () -> closePop(this::askPdf)));
        c.addView(popRow((PaperBook.sound ? "\uD83D\uDD0A" : "\uD83D\uDD07") + "  Page-turn sound", PaperBook.sound ? "On" : "Off", false, () -> {
            PaperBook.sound = !PaperBook.sound;
            pr.edit().putBoolean("sound", PaperBook.sound).apply();
            if (PaperBook.sound) PaperBook.rustle(0.7f);
            closePop(null);
            Toast.makeText(this, "Page-turn sound " + (PaperBook.sound ? "on" : "off"), Toast.LENGTH_SHORT).show();
        }));
        c.addView(popRow("\uD83C\uDF17  Look", themeNames[Math.max(0, java.util.Arrays.asList(themes).indexOf(theme))], false, () -> closePop(() ->
                popChoice(anchor, "Look", themeNames, java.util.Arrays.asList(themes).indexOf(theme), k -> {
                    pr.edit().putString("theme", themes[k]).apply();
                    int at = book != null ? book.page() : 0;
                    build();
                    if (issue != null) showIssue(issue, at, openSeq);
                    else showStart();
                }))));
        c.addView(popRow("\uD83D\uDDC2\uFE0F  Keep papers on the tablet", keepNames[Math.max(0, indexOf(keeps, keep))], false, () -> closePop(() ->
                popChoice(anchor, "Keep papers on the tablet", keepNames, indexOf(keeps, keep), k -> {
                    pr.edit().putInt("keep_days", keeps[k]).apply();
                    Epaper.cleanup(this, keeps[k]);
                }))));
        c.addView(popRow("\uD83E\uDDF9  Delete saved papers", Epaper.savedMb(this) + " MB", false, () -> closePop(() ->
                popConfirm(anchor, "Delete every saved paper from the tablet? Today's paper is brought in again when you open it.", "Delete", () -> {
                    Epaper.deleteAllSaved(this);
                    mem.evictAll();
                    Toast.makeText(this, "Saved papers deleted", Toast.LENGTH_SHORT).show();
                    open(wantDay);
                }))));
        TextView about = text("The Telegraph, exactly as it was printed, from the paper's own e-paper (main paper only). "
                + "Every other newspaper (\uD83D\uDCF0) is a replica: the app reads the paper's own website in a hidden browser and sets it "
                + "as printed pages, using only what the website shows for free.\n\nDrag the edge of a page, or tap \u25B6, to turn it. "
                + "Pinch a page to read the small print, or tap \u2922 on a page to see it full screen. Double-tap a story to save it "
                + "(it is highlighted, and kept in \uD83D\uDCDA My papers \u203A Saved stories); double-tap it again to unsave it. "
                + "Turn the tablet sideways to see two pages side by side.\n\nVersion "
                + versionName(), 12.5f, SUB2, false);
        about.setPadding(dp(16), dp(14), dp(16), dp(4));
        about.setLineSpacing(0, 1.25f);
        c.addView(about);
        pop(anchor, "Settings", c, 460);
    }

    /** Deletes one day of one paper from the tablet (to make a replica again). */
    private void deleteDay(Epaper.Issue is) {
        File dir = Epaper.dayDir(this, is.edition, is.day);
        File[] k = dir.listFiles();
        if (k != null) for (File x : k) //noinspection ResultOfMethodCallIgnored
            x.delete();
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return 0;
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private int dialogTheme() {
        return dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
    }

    // ------------------------------------------------------------------ small helpers

    private static String pretty(String day) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day);
            return new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(d);
        } catch (Exception e) {
            return day;
        }
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    private TextView roundBtn(String glyph) {
        TextView b = text(glyph, 16, 0xFFFFFFFF, false);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x33FFFFFF);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), g, null));
        return b;
    }

    private View glyphButton(String glyph, String what, View.OnClickListener l) {
        TextView t = text(glyph, 20, INK, false);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(what);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), null, null));
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return t;
    }

    private View imgButton(int res, String what, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setPadding(dp(10), dp(10), dp(10), dp(10));
        iv.setContentDescription(what);
        iv.setColorFilter(INK);
        iv.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), null, null));
        iv.setOnClickListener(l);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return iv;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ ✂ double-tap a story: highlight it and save it

    /** The saved stories of a page, shown highlighted on it. */
    private void applyMarks(Epaper.Issue is, int i, ZoomPage into) {
        if (i < 0 || i >= is.pages.size()) return;
        Epaper.Page p = is.pages.get(i);
        decode.execute(() -> {
            List<android.graphics.RectF[]> m = Stories.marks(this, is, p);
            h.post(() -> into.setMarks(m));
        });
    }

    /** A double-tap on a page: the story there is saved (highlighted, with a line round it), or unsaved if it was. */
    private void storyTap(Epaper.Issue is, int i, ZoomPage view, float fx, float fy) {
        if (i < 0 || i >= is.pages.size()) return;
        Epaper.Page p = is.pages.get(i);
        decode.execute(() -> {
            List<Stories.Story> list = Stories.onPage(this, is, p, true);
            Stories.Story st = Stories.at(list, fx, fy);
            if (st == null) {
                String why = !list.isEmpty() ? "Double-tap on a story (its headline, text or picture) to save it."
                        : is.edition.replica() ? "Stories can be saved from replicas made from now on. Make today's replica again (\u2699) to save from this one."
                        : "Could not read where the stories are on this page. Check the internet and try again.";
                h.post(() -> Toast.makeText(this, why, Toast.LENGTH_LONG).show());
                return;
            }
            if (Stories.saved(this, is, st.id)) {
                Stories.unsave(this, is, st.id);
                List<android.graphics.RectF[]> m = Stories.marks(this, is, p);
                h.post(() -> {
                    view.setMarks(m);
                    remarkOthers(is, view);
                    Toast.makeText(this, "Removed from saved stories", Toast.LENGTH_SHORT).show();
                });
                return;
            }
            try {
                Stories.save(this, is, st, i);
                List<android.graphics.RectF[]> m = Stories.marks(this, is, p);
                h.post(() -> {
                    view.setMarks(m);
                    view.flash(st.boxes);
                    remarkOthers(is, view);
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    Toast.makeText(this, "\u2702 Story saved \u2022 \uD83D\uDCDA My papers \u203A Saved stories", Toast.LENGTH_SHORT).show();
                });
            } catch (IOException | RuntimeException e) {
                h.post(() -> Toast.makeText(this, "The story could not be saved: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    /** The other page lying open (a story can go on over the page): its saved stories highlighted again. */
    private void remarkOthers(Epaper.Issue is, ZoomPage tapped) {
        if (book == null || issue != is) return;
        book.eachPage((idx, z) -> { if (z != tapped) applyMarks(is, idx, z); });
    }

    /** ✂ Saved stories: every story your sir saved, newest first. */
    private void showStories(View anchor) {
        List<Stories.Clip> all = Stories.all(this);
        LinearLayout c = column();
        if (all.isEmpty()) {
            TextView none = text("No stories saved yet.\n\nDouble-tap a story on any page of a paper: it is highlighted, and saved here "
                    + "with its pictures. Double-tap it again to unsave it.", 15, SUB2, false);
            none.setPadding(dp(16), dp(10), dp(16), dp(16));
            c.addView(none);
            pop(anchor, "\u2702 Saved stories", c, 520);
            return;
        }
        for (Stories.Clip k : all) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(dark ? 0xFF2A2925 : 0xFFF4F1EA);
            row.addView(iv, new LinearLayout.LayoutParams(dp(92), dp(72)));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(dp(12), 0, 0, 0);
            TextView t = text(k.title, 14.5f, INK, true);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(t);
            words.addView(text(k.paper + " \u2022 " + pretty(k.day) + (k.pages.isEmpty() ? "" : " \u2022 page " + k.pages), 12, SUB2, false));
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), null, round(0x00FFFFFF, 12)));
            row.setOnClickListener(v -> closePop(() -> showClip(k)));
            row.setOnLongClickListener(v -> {
                closePop(() -> popConfirm(null, "Delete the saved story \u201C" + k.title + "\u201D?", "Delete", () -> {
                    Stories.delete(k);
                    mem.evictAll();
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
                }));
                return true;
            });
            File first = k.part(1);
            decode.execute(() -> {
                Bitmap b = small(first, dp(184));
                if (b != null) h.post(() -> iv.setImageBitmap(b));
            });
            c.addView(row);
        }
        TextView note = text("Tap a story to read it. Hold it to delete it.", 12.5f, SUB2, false);
        note.setPadding(dp(12), dp(10), dp(12), dp(4));
        c.addView(note);
        pop(anchor, "\u2702 Saved stories  (" + all.size() + ")", c, 620);
    }

    /** A picture from the tablet, at about the width given. */
    private static Bitmap small(File f, int width) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= width) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    private FrameLayout fullLayer;
    private Runnable fullClosed;

    /** A full-screen sheet over everything (the page full screen, a saved story), the tablet's bars hidden. */
    private FrameLayout openFull(Runnable onClose) {
        closeFullNow();
        FrameLayout L = new FrameLayout(this);
        L.setBackgroundColor(dark ? 0xFF0B0B0A : 0xFF24221F);
        L.setClickable(true);
        root.addView(L, new FrameLayout.LayoutParams(-1, -1));
        fullLayer = L;
        fullClosed = onClose;
        bars(false);
        L.setAlpha(0f);
        L.setScaleX(0.96f);
        L.setScaleY(0.96f);
        L.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Motion.ms(240)).start();
        return L;
    }

    private void closeFull() {
        if (fullLayer == null) return;
        FrameLayout L = fullLayer;
        Runnable after = fullClosed;
        fullLayer = null;
        fullClosed = null;
        bars(true);
        L.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(Motion.ms(200)).withEndAction(() -> root.removeView(L)).start();
        if (after != null) after.run();
    }

    private void closeFullNow() {
        if (fullLayer != null) root.removeView(fullLayer);
        fullLayer = null;
        fullClosed = null;
    }

    /** The tablet's status and navigation bars: hidden for full screen (a swipe from the edge shows them for a moment). */
    private void bars(boolean show) {
        Window w = getWindow();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c == null) return;
            if (show) c.show(android.view.WindowInsets.Type.systemBars());
            else {
                c.hide(android.view.WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            //noinspection deprecation
            w.getDecorView().setSystemUiVisibility(show ? 0 : View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    /** A round button on a full-screen sheet. */
    private TextView fullButton(String s, String what, View.OnClickListener l) {
        TextView b = text(s, 20, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(what);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xA6000000);
        b.setBackground(g);
        b.setElevation(dp(6));
        b.setOnClickListener(l);
        return b;
    }

    private int maxPage;

    /**
     * ⤢ One page full screen: the same newspaper, one page at a time, filling the screen. Drag the corner or tap ◀ ▶ and
     * the page curls over as in the book; pinch to zoom; double-tap a story to save it. ⤡ on the page goes back.
     */
    private void showMax(Epaper.Issue is, int start) {
        maxPage = Math.max(0, Math.min(is.pages.size() - 1, start));
        TextView label = text("", 14, 0xFFFFFFFF, true);
        label.setPadding(dp(10), 0, dp(10), 0);
        PaperBook[] full = new PaperBook[1];
        FrameLayout L = openFull(() -> {
            if (book != null && issue == is) {
                int was = book.page();
                book.goTo(maxPage);
                if (book.page() == was) book.refresh();      // a story saved full screen shows highlighted in the book too
            }
        });
        full[0] = new PaperBook(this, new PaperBook.Host() {
            @Override
            public void load(int i, ZoomPage into) { loadPage(is, i, into, openSeq); }

            @Override
            public void moved(int page, boolean spread) {
                maxPage = page;
                String sec = sectionOf(is, page);
                label.setText("Page " + (page + 1) + " of " + is.pages.size() + (sec.isEmpty() ? "" : "  \u2022  " + sec));
                for (int k = 1; k <= 2; k++) if (page + k < is.pages.size()) warm(is, page + k);
                if (page > 0) warm(is, page - 1);
            }

            @Override
            public void maximize(int page) { closeFull(); }

            @Override
            public void doubleTap(int page, ZoomPage view, float fx, float fy) { storyTap(is, page, view, fx, fy); }
        }, is.pages.size(), maxPage, 1625f / 2513f, dark, true);
        full[0].setCorner("\u2921", "Back to the newspaper from page %d");
        L.addView(full[0], new FrameLayout.LayoutParams(-1, -1));
        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(round(0xA6000000, 26));
        pill.setPadding(dp(6), dp(4), dp(6), dp(4));
        pill.setElevation(dp(10));
        TextView prev = text("\u25C0", 18, 0xFFFFFFFF, true);
        TextView next = text("\u25B6", 18, 0xFFFFFFFF, true);
        for (TextView t : new TextView[]{prev, next}) { t.setPadding(dp(14), dp(8), dp(14), dp(8)); t.setGravity(Gravity.CENTER); }
        prev.setContentDescription("Page before");
        next.setContentDescription("Page after");
        prev.setOnClickListener(v -> full[0].turn(-1));          // the page curls back, with its sound
        next.setOnClickListener(v -> full[0].turn(1));           // the page curls over, with its sound
        pill.addView(prev);
        pill.addView(label);
        pill.addView(next);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-2, -2);
        pp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        pp.bottomMargin = dp(14);
        L.addView(pill, pp);
    }

    /** A saved story: its headline, where it came from, and every part of it (pictures and all). Tap a part to zoom. */
    private void showClip(Stories.Clip k) {
        FrameLayout L = openFull(null);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(18), dp(22), dp(18), dp(40));
        TextView t = text(k.title, 22, 0xFFF4F1EA, true);
        t.setPadding(dp(4), 0, dp(70), dp(4));
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView src = text(k.paper + " \u2022 " + pretty(k.day) + (k.pages.isEmpty() ? "" : " \u2022 page " + k.pages), 13, 0xFFB8B2A6, false);
        src.setPadding(dp(4), 0, 0, dp(14));
        col.addView(src, new LinearLayout.LayoutParams(-1, -2));
        int width = Math.min(root.getWidth() - dp(36), dp(900));
        for (int n = 1; n <= k.parts; n++) {
            File f = k.part(n);
            if (!f.exists()) continue;
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackgroundColor(0xFFF4F1EA);
            iv.setElevation(dp(3));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, -2);
            lp.bottomMargin = dp(14);
            col.addView(iv, lp);
            iv.setOnClickListener(v -> zoomPart(f));
            decode.execute(() -> {
                Bitmap b = small(f, Math.round(width * 1.5f));
                if (b != null) h.post(() -> iv.setImageBitmap(b));
            });
        }
        TextView hint = text("Tap a part to zoom in.", 12.5f, 0xFFB8B2A6, false);
        col.addView(hint);
        sv.addView(col);
        L.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        TextView x = fullButton("\u2715", "Close", v -> closeFull());
        FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(dp(50), dp(50));
        xp.gravity = Gravity.TOP | Gravity.END;
        xp.setMargins(0, dp(16), dp(16), 0);
        L.addView(x, xp);
    }

    /** One part of a saved story, full screen, to pinch and read the small print. */
    private void zoomPart(File f) {
        FrameLayout L = new FrameLayout(this);
        L.setBackgroundColor(0xF2000000);
        L.setClickable(true);
        ZoomPage zp = new ZoomPage(this, 0xFF000000, 0xFFB8B2A6);
        zp.setNote("Bringing it in\u2026");
        L.addView(zp, new FrameLayout.LayoutParams(-1, -1));
        TextView x = fullButton("\u2715", "Close", v -> root.removeView(L));
        FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(dp(50), dp(50));
        xp.gravity = Gravity.TOP | Gravity.END;
        xp.setMargins(0, dp(16), dp(16), 0);
        L.addView(x, xp);
        root.addView(L, new FrameLayout.LayoutParams(-1, -1));
        zoomLayer = L;
        decode.execute(() -> {
            Bitmap b = small(f, 2400);
            h.post(() -> { if (b != null) zp.setBitmap(b); });
        });
    }

    private FrameLayout zoomLayer;
}
