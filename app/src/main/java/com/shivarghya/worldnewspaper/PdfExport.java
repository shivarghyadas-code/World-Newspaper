package com.shivarghya.worldnewspaper;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * All saved news as one A4 PDF: a cover with contents, then one section per topic (each on a new page, news grouped
 * by date, newest first), and last "My words" (A-Z, with Bengali meanings; the fitting meaning in yellow).
 */
final class PdfExport {
    private PdfExport() {}

    /** The order of the sections in the PDF. */
    static final String[] ORDER = {Topics.SPORTS, Topics.SCIENCE, Topics.SPACE, Topics.TECH, Topics.NATURE,
            Topics.INCIDENT, Topics.KOLKATA, Topics.HEALTH, Topics.FILMS, Topics.BUSINESS, Topics.CRIME, Topics.MINE,
            Topics.RESEARCH};

    private static final int W = 595, H = 842, M = 48, BOTTOM = H - 56;   // A4 in points, margins

    private static final class Pager {
        final PdfDocument doc = new PdfDocument();
        PdfDocument.Page page;
        Canvas canvas;
        float y;
        int number;
        final TextPaint foot = paint(8.5f, 0xFF94A3B8, false);

        void newPage() {
            finishPage();
            number++;
            page = doc.startPage(new PdfDocument.PageInfo.Builder(W, H, number).create());
            canvas = page.getCanvas();
            y = M;
        }

        void finishPage() {
            if (page == null) return;
            if (number > 1) canvas.drawText("World Newspaper  •  page " + number, M, H - 30, foot);
            doc.finishPage(page);
            page = null;
        }

        /** Makes sure at least {@code need} points are left on this page. */
        void room(float need) {
            if (page == null || y + need > BOTTOM) newPage();
        }

        /** Draws text across pages if needed. */
        void text(CharSequence s, TextPaint p, float before, float after, float indent) {
            if (s == null || s.length() == 0) return;
            if (page == null) newPage();
            y += before;
            int width = (int) (W - 2 * M - indent);
            StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), p, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0, 1.18f).build();
            for (int i = 0; i < l.getLineCount(); i++) {
                float top = l.getLineTop(i), bottom = l.getLineBottom(i), lh = bottom - top;
                if (y + lh > BOTTOM) newPage();
                canvas.save();
                canvas.clipRect(M + indent, y, W - M, y + lh);
                canvas.translate(M + indent, y - top);
                l.draw(canvas);
                canvas.restore();
                y += lh;
            }
            y += after;
        }

        void line(int color) {
            if (page == null) newPage();
            Paint p = new Paint();
            p.setColor(color);
            p.setStrokeWidth(0.8f);
            canvas.drawLine(M, y, W - M, y, p);
            y += 6;
        }
    }

    static TextPaint paint(float size, int color, boolean bold) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        if (bold) p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return p;
    }

    /** What goes into the PDF. */
    static final int EVERYTHING = 0, NEWS_ONLY = 1, WORDS_ONLY = 2;

    /** @return how many news (or, for WORDS_ONLY, how many words) were written */
    static int write(Db db, OutputStream os, int mode) throws IOException {
        return write(null, db, os, mode, null, null, false, null);
    }

    /** The stories a PDF of these dates holds (From and To included; null = no limit). */
    static List<Db.News> storiesFor(Db db, int mode, String from, String to) {
        List<Db.News> out = new ArrayList<>();
        if (mode == WORDS_ONLY) return out;
        for (Db.News n : db.list(null, null, false, 100000)) {
            if (from != null && n.day.compareTo(from) < 0) continue;
            if (to != null && n.day.compareTo(to) > 0) continue;
            out.add(n);
        }
        return out;
    }

    /**
     * The news of the days From..To (with its pictures when {@code pics}); the ids of the stories written go into
     * {@code ids}, so they can be removed from the app afterwards if you want.
     */
    static int write(android.content.Context ctx, Db db, OutputStream os, int mode, String from, String to, boolean pics,
                     List<Long> ids) throws IOException {
        List<Db.News> all = storiesFor(db, mode, from, to);
        if (ids != null) for (Db.News n : all) ids.add(n.id);
        java.util.Set<Long> inRange = new java.util.HashSet<>();
        for (Db.News n : all) inRange.add(n.id);
        boolean ranged = mode != WORDS_ONLY && (from != null || to != null);
        Map<String, List<Db.News>> by = new LinkedHashMap<>();
        for (String t : Topics.ALL) by.put(t, new ArrayList<>());      // one section per newspaper
        for (String t : ORDER) by.put(t, new ArrayList<>());
        for (Db.News n : all) {
            List<Db.News> l = by.get(n.topic);
            if (l == null) {
                l = new ArrayList<>();
                by.put(n.topic, l);
            }
            l.add(n);
        }
        List<Db.Word> words = mode == NEWS_ONLY ? new ArrayList<>() : db.allWords(null);
        if (ranged) {
            // with dates: the words of these stories (and the ones saved on these days)
            List<Db.Word> keep = new ArrayList<>();
            SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            for (Db.Word w : words) {
                String d = df.format(new Date(w.saved));
                if (inRange.contains(w.newsId) || ((from == null || d.compareTo(from) >= 0) && (to == null || d.compareTo(to) <= 0))) keep.add(w);
            }
            words = keep;
        }
        Collections.sort(words, (a, b) -> a.word.compareToIgnoreCase(b.word));

        TextPaint h1 = paint(30, 0xFF1E3A8A, true), sub = paint(13, 0xFF475569, false), small = paint(10, 0xFF64748B, false);
        TextPaint secP = paint(21, Color.WHITE, true), dayP = paint(11.5f, 0xFF334155, true);
        TextPaint titleP = paint(14, 0xFF0F172A, true), metaP = paint(9, 0xFF64748B, false), body = paint(11, 0xFF1F2937, false);
        TextPaint gkP = paint(10.5f, 0xFF78350F, false), wordHead = paint(10, 0xFF0F766E, true), wordP = paint(10.5f, 0xFF134E4A, false);
        TextPaint tocP = paint(12.5f, 0xFF0F172A, false);
        TextPaint mathHead = paint(10, 0xFF6D28D9, true), mathP = paint(13, 0xFF111827, true), mathCtx = paint(9, 0xFF64748B, false);
        mathP.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD));

        Pager pg = new Pager();
        // ---------------------------------------------------------------- cover
        pg.newPage();
        pg.y = 170;
        pg.text(mode == WORDS_ONLY ? "📖  My words" : "📰  World Newspaper", h1, 0, 8, 0);
        pg.text(mode == WORDS_ONLY ? "Every word I saved, A to Z, with its Bengali meanings"
                : mode == NEWS_ONLY ? "My newspaper diary — only the news, section by section"
                : "My newspaper diary — every story, section by section", sub, 0, 22, 0);
        String exported = new SimpleDateFormat("d MMMM yyyy, h:mm a", Locale.ENGLISH).format(new Date());
        String range = all.isEmpty() ? "" : Db.prettyDay(all.get(all.size() - 1).day) + "  →  " + Db.prettyDay(all.get(0).day);
        pg.text("Exported on " + exported, small, 0, 2, 0);
        if (!range.isEmpty()) pg.text("News from " + range, small, 0, 26, 0);
        pg.line(0xFFCBD5E1);
        pg.text("Contents", paint(15, 0xFF1E3A8A, true), 6, 8, 0);
        int sectionNo = 0;
        for (Map.Entry<String, List<Db.News>> e : by.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            sectionNo++;
            pg.text(sectionNo + ".  " + Topics.emoji(e.getKey()) + "  " + Topics.name(e.getKey()) + "  —  "
                    + e.getValue().size() + (e.getValue().size() == 1 ? " story" : " stories"), tocP, 0, 6, 8);
        }
        if (!words.isEmpty()) {
            sectionNo++;
            pg.text(sectionNo + ".  📖  My words  —  " + words.size() + (words.size() == 1 ? " word" : " words"),
                    tocP, 0, 6, 8);
        }
        if (mode != WORDS_ONLY && all.isEmpty()) pg.text("No news saved yet.", sub, 10, 0, 0);
        if (mode == WORDS_ONLY && words.isEmpty()) pg.text("No words saved yet.", sub, 10, 0, 0);

        // ---------------------------------------------------------------- one section per topic
        sectionNo = 0;
        for (Map.Entry<String, List<Db.News>> e : by.entrySet()) {
            List<Db.News> list = e.getValue();
            if (list.isEmpty()) continue;
            sectionNo++;
            pg.newPage();
            sectionHeader(pg, sectionNo + ".  " + Topics.emoji(e.getKey()) + "  " + Topics.name(e.getKey()),
                    Topics.color(e.getKey()), secP);
            String day = "";
            for (Db.News n : list) {
                if (!n.day.equals(day)) {
                    day = n.day;
                    pg.room(90);
                    pg.text(Db.prettyDay(day), dayP, 10, 4, 0);
                    pg.line(0xFFE2E8F0);
                }
                pg.room(80);
                pg.text(n.title, titleP, 6, 3, 0);
                String when = new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date(n.time));
                pg.text(n.source + "  •  " + when + (n.checked.isEmpty() ? "" : "  •  ✅ " + n.checked)
                        + (n.grammar.isEmpty() ? "" : "  •  ✍️ Grammar checked"), metaP, 0, 6, 0);
                if (pics && ctx != null) {
                    // up to 3 real article pictures (from the picture store, downloaded if needed)
                    List<String[]> ps = Media.split(n.pics);
                    for (int k = 0; k < ps.size() && k < 3; k++) picture(pg, ctx, ps.get(k)[0], ps.get(k)[1], metaP);
                }
                List<String> lines = new ArrayList<>();
                for (String l : n.pointList()) lines.add(Extract.repair(l));
                for (int i = 0; i < lines.size(); i += 3) {
                    pg.text(String.join(" ", lines.subList(i, Math.min(lines.size(), i + 3))), body, 0, 6, 0);
                }
                List<String[]> math = Media.split(n.math);
                if (!math.isEmpty()) {
                    pg.text("\uD83E\uDDEE Mathematical form (as printed in the article)", mathHead, 2, 3, 8);
                    for (String[] m : math) {
                        pg.text(m[0], mathP, 2, 1, 24);
                        if (!m[1].isEmpty()) pg.text(m[1], mathCtx, 0, 4, 24);
                    }
                }
                if (!n.gk.isEmpty()) pg.text("📝 Remember: " + n.gk, gkP, 2, 6, 8);
                List<Db.Word> ws = mode == NEWS_ONLY ? new ArrayList<>() : db.wordsFor(n.id);
                if (!ws.isEmpty()) {
                    pg.text("📖 Words from this news", wordHead, 2, 2, 8);
                    for (Db.Word w : ws) pg.text(wordLine(w), wordP, 0, 3, 16);
                }
                pg.y += 10;
            }
        }

        // ---------------------------------------------------------------- my words
        if (!words.isEmpty()) {
            sectionNo++;
            pg.newPage();
            sectionHeader(pg, sectionNo + ".  📖  My words", 0xFF0F766E, secP);
            char letter = 0;
            for (Db.Word w : words) {
                char first = w.word.isEmpty() ? '#' : Character.toUpperCase(w.word.charAt(0));
                if (first != letter) {
                    letter = first;
                    pg.room(60);
                    pg.text(String.valueOf(letter), paint(14, 0xFF0F766E, true), 8, 2, 0);
                }
                pg.room(40);
                pg.text(wordLine(w), wordP, 0, 1, 8);
                if (!w.title.isEmpty()) pg.text("from: " + w.title, metaP, 0, 6, 24);
            }
        }

        pg.finishPage();
        try {
            pg.doc.writeTo(os);
        } finally {
            pg.doc.close();
        }
        return mode == WORDS_ONLY ? words.size() : all.size();
    }

    /** One article picture across the page (at most 300 points high), with its caption. */
    private static void picture(Pager pg, android.content.Context ctx, String url, String cap, TextPaint capP) {
        android.graphics.Bitmap b = Pics.forPdf(ctx, url);
        if (b == null) return;
        try {
            float maxW = W - 2 * M, maxH = 300;
            float s = Math.min(maxW / b.getWidth(), maxH / b.getHeight());
            float w = b.getWidth() * s, h = b.getHeight() * s;
            pg.room(h + 24);
            android.graphics.RectF r = new android.graphics.RectF(M, pg.y + 2, M + w, pg.y + 2 + h);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            pg.canvas.drawBitmap(b, null, r, p);
            pg.y += h + 4;
            if (cap != null && !cap.isEmpty()) pg.text(cap, capP, 0, 6, 0);
            else pg.y += 6;
        } finally {
            b.recycle();
        }
    }

    private static void sectionHeader(Pager pg, String title, int color, TextPaint p) {
        Paint bg = new Paint();
        bg.setColor(color);
        pg.canvas.drawRoundRect(M - 6, pg.y - 4, W - M + 6, pg.y + 34, 10, 10, bg);
        pg.text(title, p, 2, 16, 6);
    }

    /** "word  —  1. meaning   2. meaning" with the fitting meaning on yellow. */
    private static CharSequence wordLine(Db.Word w) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(w.word);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("  —  ");
        List<String> ls = Translate.lines(w.meaning);
        if (ls.isEmpty()) sb.append("(no meaning saved)");
        for (int i = 0; i < ls.size(); i++) {
            if (i > 0) sb.append("    ");
            int start = sb.length();
            sb.append(ls.size() > 1 ? (i + 1) + ". " + ls.get(i) : ls.get(i));
            if (ls.size() > 1 && i == w.best) {
                sb.setSpan(new BackgroundColorSpan(0xFFFDE047), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(0xFF1F2937), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb;
    }
}
