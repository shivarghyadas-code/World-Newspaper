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
        catalog = loadCatalog();
        paperId = pr.getString("paper", TELEGRAPH);
        if (paper(paperId) == null) paperId = TELEGRAPH;
        edition = currentEdition();
        root = new FrameLayout(this);
        setContentView(root);
        build();
        open(null);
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
        bar.addView(glyphButton("\uD83D\uDCF0", "Newspapers", v -> pickPaper()));
        bar.addView(glyphButton("\u2630", "Sections", v -> showSections()));
        bar.addView(imgButton(R.drawable.ic_btn_calendar, "Choose a date", v -> pickDate()));
        bar.addView(imgButton(R.drawable.ic_btn_settings, "Settings", v -> showSettings()));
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

    /** 📰 Every newspaper: The Telegraph (its printed e-paper) first, then the replicas, grouped by country. */
    private void pickPaper() {
        List<String> ids = new ArrayList<>();
        List<CharSequence> names = new ArrayList<>();
        ids.add(TELEGRAPH);
        names.add("\uD83C\uDDEE\uD83C\uDDF3  The Telegraph  \u2022  printed e-paper");
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject p = catalog.optJSONObject(i);
            if (p == null || TELEGRAPH.equals(p.optString("id"))) continue;
            ids.add(p.optString("id"));
            names.add(flag(p.optString("cc")) + "  " + p.optString("name") + "  \u2022  " + Papers_countryName(p.optString("cc")) + " (replica)");
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Newspapers")
                .setSingleChoiceItems(names.toArray(new CharSequence[0]), Math.max(0, ids.indexOf(paperId)), (d, w) -> {
                    d.dismiss();
                    paperId = ids.get(w);
                    pr.edit().putString("paper", paperId).apply();
                    edition = currentEdition();
                    title.setText(paperName());
                    mem.evictAll();
                    open(null);
                }).show();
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

    private void showSections() {
        if (issue == null || book == null) return;
        Map<String, Integer> secs = issue.sections();
        List<String> names = new ArrayList<>();
        List<Integer> pages = new ArrayList<>();
        if (secs.isEmpty() || !secs.containsValue(1)) {
            names.add("Front page  \u2022  page 1");
            pages.add(1);
        }
        for (Map.Entry<String, Integer> e : secs.entrySet()) {
            names.add(e.getKey() + "  \u2022  page " + e.getValue());
            pages.add(e.getValue());
        }
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Sections")
                .setItems(names.toArray(new CharSequence[0]), (d, w) -> book.jump(pages.get(w) - 1))
                .show();
    }

    private void pickDate() {
        Calendar c = Calendar.getInstance();
        if (issue != null) {
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(issue.day);
                if (d != null) c.setTime(d);
            } catch (java.text.ParseException ignored) {
                // today
            }
        }
        DatePickerDialog dp = new DatePickerDialog(this, dialogTheme(), (v, y, m, d) -> {
            String day = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            open(day);
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        dp.getDatePicker().setMaxDate(System.currentTimeMillis());
        dp.show();
    }

    private void showSettings() {
        String[] themes = {"system", "light", "dark"};
        String[] themeNames = {"Same as the tablet", "Light", "Dark"};
        int[] keeps = {7, 14, 30, 0};
        String[] keepNames = {"7 days", "14 days", "30 days", "Always"};
        String theme = pr.getString("theme", "system");
        int keep = pr.getInt("keep_days", 14);
        boolean replica = edition.replica();
        String[] rows = {
                replica ? "\uD83D\uDD04  Make today's replica again (newest news)" : "\uD83D\uDDDE\uFE0F  Edition: " + edition.name,
                "\uD83D\uDCC4  Save this paper as PDF",
                "\uD83C\uDF17  Look: " + themeNames[Math.max(0, java.util.Arrays.asList(themes).indexOf(theme))],
                "\uD83D\uDDC2\uFE0F  Keep papers on the tablet: " + keepNames[Math.max(0, indexOf(keeps, keep))],
                "\uD83E\uDDF9  Delete saved papers (" + Epaper.savedMb(this) + " MB)",
                "\u2139\uFE0F  About"
        };
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Settings")
                .setItems(rows, (d, w) -> {
                    if (w == 0 && replica) {
                        if (issue != null) deleteDay(issue);
                        mem.evictAll();
                        open(null);
                        return;
                    }
                    if (w == 1) {
                        askPdf();
                        return;
                    }
                    if (w > 1) w--;
                    if (w == 0) {
                        String[] eds = Epaper.editionNames().toArray(new String[0]);
                        new AlertDialog.Builder(this, dialogTheme()).setTitle("Edition")
                                .setSingleChoiceItems(eds, java.util.Arrays.asList(Epaper.EDITIONS).indexOf(edition), (dd, k) -> {
                                    dd.dismiss();
                                    pr.edit().putString("edition", Epaper.EDITIONS[k].id).apply();
                                    edition = currentEdition();
                                    open(null);
                                }).show();
                    } else if (w == 1) {
                        new AlertDialog.Builder(this, dialogTheme()).setTitle("Look")
                                .setSingleChoiceItems(themeNames, java.util.Arrays.asList(themes).indexOf(theme), (dd, k) -> {
                                    dd.dismiss();
                                    pr.edit().putString("theme", themes[k]).apply();
                                    int at = book != null ? book.page() : 0;
                                    build();
                                    if (issue != null) showIssue(issue, at, openSeq);
                                }).show();
                    } else if (w == 2) {
                        new AlertDialog.Builder(this, dialogTheme()).setTitle("Keep papers on the tablet")
                                .setSingleChoiceItems(keepNames, indexOf(keeps, keep), (dd, k) -> {
                                    dd.dismiss();
                                    pr.edit().putInt("keep_days", keeps[k]).apply();
                                    Epaper.cleanup(this, keeps[k]);
                                }).show();
                    } else if (w == 3) {
                        new AlertDialog.Builder(this, dialogTheme())
                                .setMessage("Delete every saved paper from the tablet? Today's paper is brought in again when you open it.")
                                .setPositiveButton("Delete", (dd, k) -> {
                                    Epaper.deleteAllSaved(this);
                                    mem.evictAll();
                                    Toast.makeText(this, "Saved papers deleted", Toast.LENGTH_SHORT).show();
                                    open(wantDay);
                                })
                                .setNegativeButton("Cancel", null).show();
                    } else {
                        new AlertDialog.Builder(this, dialogTheme()).setTitle("World Newspaper")
                                .setMessage("The Telegraph, exactly as it was printed, from the paper's own e-paper "
                                        + "(epaper.telegraphindia.com).\n\nEvery other newspaper (\uD83D\uDCF0) is a replica: the app reads "
                                        + "the paper's own website in a hidden browser and sets it as printed pages. Only what the "
                                        + "website shows for free is used.\n\nDrag the edge of a page, or tap \u25B6, to turn it. "
                                        + "Pinch or double-tap a page to read the small print. Turn the tablet sideways to see "
                                        + "two pages side by side.\n\nVersion " + versionName())
                                .setPositiveButton("OK", null).show();
                    }
                }).show();
    }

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
}
