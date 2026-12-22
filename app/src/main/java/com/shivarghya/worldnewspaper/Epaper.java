package com.shivarghya.worldnewspaper;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Telegraph's own e-paper (epaper.telegraphindia.com): the printed newspaper, page by page, exactly as it was printed.
 * Each page of an edition has a page of its own on the e-paper site, and that page lists every page of the day with its
 * picture. The app reads that list and brings the full-size page pictures from the paper's own server, kept on the
 * tablet so a day's paper can be read again without the internet.
 */
final class Epaper {
    private Epaper() {}

    static final String SITE = "https://epaper.telegraphindia.com";
    private static final String IMG = "https://assets-abp.ttef.in/ttlive/";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14; SM-X710) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    /** An edition of the paper: its name, and its path on the e-paper site. */
    static final class Edition {
        final String id, name, path;
        Edition(String id, String name, String path) { this.id = id; this.name = name; this.path = path; }

        /** A replica edition (made from the paper's website by Replica), not a printed e-paper. */
        boolean replica() { return path == null; }
    }

    /** The replica edition of a newspaper from the list (papers.json). */
    static Edition replica(String paperId, String name) {
        return new Edition("r_" + paperId, name, null);
    }

    static final Edition[] EDITIONS = {
            new Edition("calcutta", "Calcutta", "calcutta-edition/29"),
            new Edition("nbengal", "North Bengal", "nbengal/30"),
            new Edition("sbengal", "South Bengal", "sbengal-midnapurnadia/31"),
    };

    static Edition edition(String id) {
        for (Edition e : EDITIONS) if (e.id.equals(id)) return e;
        return EDITIONS[0];
    }

    /** One printed page: its number, the id of its picture, and the section it starts (or ""). */
    static final class Page {
        final int num;
        final String id;
        String section = "";
        Page(int num, String id) { this.num = num; this.id = id; }
    }

    /** A day of one edition: its pages, in order. */
    static final class Issue {
        final Edition edition;
        final String day;          // yyyy-MM-dd
        final List<Page> pages = new ArrayList<>();
        Issue(Edition e, String day) { edition = e; this.day = day; }

        /** The first page of each section, in order: "Front Page" -> 1, "Foreign" -> 2 ... */
        Map<String, Integer> sections() {
            Map<String, Integer> m = new LinkedHashMap<>();
            for (Page p : pages) if (!p.section.isEmpty() && !m.containsKey(p.section)) m.put(p.section, p.num);
            return m;
        }
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    /** The newest day the e-paper has for this edition (the paper of the day comes out early in the morning). */
    static String latestDay(Edition e) throws IOException {
        if (e.replica()) return today();
        String home = text(SITE + "/");
        Matcher m = Pattern.compile(Pattern.quote(e.path) + "/(\\d{4}-\\d\\d-\\d\\d)/page-1\\.html").matcher(home);
        String best = "";
        while (m.find()) if (m.group(1).compareTo(best) > 0) best = m.group(1);
        return best.isEmpty() ? today() : best;
    }

    /** Every page of one day's paper, read from the e-paper's own list of pages. Saved, so it opens without the internet. */
    static Issue issue(Context ctx, Edition e, String day) throws IOException {
        File dir = dayDir(ctx, e, day);
        File list = new File(dir, "pages.txt");
        Issue is = new Issue(e, day);
        if (list.exists()) {
            String s = new String(readAll(new java.io.FileInputStream(list)), StandardCharsets.UTF_8);
            for (String line : s.split("\n")) {
                String[] f = line.split("\t", -1);
                if (f.length < 2) continue;
                try {
                    Page p = new Page(Integer.parseInt(f[0]), f[1]);
                    if (f.length > 2) p.section = f[2];
                    is.pages.add(p);
                } catch (NumberFormatException ignored) { }
            }
            if (!is.pages.isEmpty()) return mainOnly(is);
        }
        if (e.replica()) throw new IOException(NOT_MADE);
        String html = text(SITE + "/" + e.path + "/" + day + "/page-1.html");
        String pre = Pattern.quote(e.path + "/" + day + "/page-");
        // each page's link is followed by its small picture: page-N.html ... thumbs/ID.png
        Matcher m = Pattern.compile("(?<!t2/)" + pre + "(\\d+)\\.html[\\s\\S]{0,400}?webepaper/photos/thumbs/(\\d+)\\.png").matcher(html);
        Map<Integer, Page> byNum = new java.util.TreeMap<>();
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (!byNum.containsKey(n)) byNum.put(n, new Page(n, m.group(2)));
        }
        // section names: <a href=".../page-N.html" ...>Front Page</a>
        Matcher s = Pattern.compile("(?<!t2/)" + pre + "(\\d+)\\.html\"[^>]*>\\s*([A-Za-z][A-Za-z0-9 &'\\-]{1,30}?)\\s*<").matcher(html);
        while (s.find()) {
            Page p = byNum.get(Integer.parseInt(s.group(1)));
            if (p != null && p.section.isEmpty()) p.section = s.group(2).trim();
        }
        if (byNum.isEmpty()) {
            // the list could not be read: at least the page itself
            Matcher one = Pattern.compile("webepaper/photos/(\\d+)\\.png").matcher(html);
            if (one.find()) byNum.put(1, new Page(1, one.group(1)));
        }
        if (byNum.isEmpty()) throw new IOException("The paper for " + day + " is not out yet.");
        is.pages.addAll(byNum.values());
        dir.mkdirs();
        StringBuilder sb = new StringBuilder();
        for (Page p : is.pages) sb.append(p.num).append('\t').append(p.id).append('\t').append(p.section).append('\n');
        try (FileOutputStream o = new FileOutputStream(list)) {
            o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        }
        return mainOnly(is);
    }

    /** Supplements printed with the paper (T2 and the like): left out, only the main newspaper is shown. */
    private static final Pattern EXTRA = Pattern.compile("(?i)^(t\\s?2|t2\\b.*|supplement.*|classifieds?|graphiti|telekids|know ?how|careers?|property|matrimonial.*|jobs.*)$");

    /** Only the main newspaper: the pages before the first supplement (T2 ...). Replicas are kept whole. */
    static Issue mainOnly(Issue is) {
        if (is.edition.replica()) return is;
        int cut = -1;
        for (int i = 1; i < is.pages.size(); i++) {
            if (EXTRA.matcher(is.pages.get(i).section.trim()).matches()) { cut = i; break; }
        }
        if (cut > 0) is.pages.subList(cut, is.pages.size()).clear();
        return is;
    }

    /** The picture of one page, on the tablet (brought from the paper's server the first time). */
    static File pageFile(Context ctx, Issue is, Page p) throws IOException {
        File f = new File(dayDir(ctx, is.edition, is.day), p.num + ".img");
        if (f.exists() && f.length() > 1000) return f;
        if (is.edition.replica()) throw new IOException("This page of the replica is missing. Make the replica again.");
        byte[] data;
        try {
            data = bytes(IMG + is.day.replace("-", "") + "/webepaper/photos/" + p.id + ".png");
        } catch (IOException first) {
            // the picture lives under another date folder: the page itself says where
            String html = text(SITE + "/" + is.edition.path + "/" + is.day + "/page-" + p.num + ".html");
            Matcher m = Pattern.compile("(https?://[^\"'\\s]*?/webepaper/photos/\\d+\\.(?:png|jpg))").matcher(html);
            if (!m.find()) throw first;
            data = bytes(m.group(1));
        }
        File tmp = new File(f.getPath() + ".part");
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(data);
        }
        if (!tmp.renameTo(f)) throw new IOException("could not save the page");
        // where each story sits on the page (for double-tap: highlight and save a story), read once with the page
        File map = new File(f.getParentFile(), p.num + ".map");
        if (!map.exists()) {
            try { Stories.fetchTelegraph(is, p, map); } catch (IOException | RuntimeException ignored) { /* read later, when a story is tapped */ }
        }
        return f;
    }

    static boolean have(Context ctx, Issue is, Page p) {
        File f = new File(dayDir(ctx, is.edition, is.day), p.num + ".img");
        return f.exists() && f.length() > 1000;
    }

    /** The replica of this day has not been made yet. */
    static final String NOT_MADE = "not made yet";

    static File dayDir(Context ctx, Edition e, String day) {
        return new File(new File(new File(ctx.getFilesDir(), "paper"), e.id), day);
    }

    /** Deletes saved papers older than the number of days chosen (0 = keep all). */
    static void cleanup(Context ctx, int keepDays) {
        if (keepDays <= 0) return;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.DAY_OF_YEAR, -keepDays);
        String oldest = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
        File root = new File(ctx.getFilesDir(), "paper");
        File[] eds = root.listFiles();
        if (eds == null) return;
        for (File ed : eds) {
            File[] days = ed.listFiles();
            if (days == null) continue;
            for (File d : days) if (d.getName().compareTo(oldest) < 0) deleteAll(d);
        }
    }

    /** How much space the saved papers take, in MB. */
    static long savedMb(Context ctx) {
        return size(new File(ctx.getFilesDir(), "paper")) / (1024 * 1024);
    }

    static void deleteAllSaved(Context ctx) {
        deleteAll(new File(ctx.getFilesDir(), "paper"));
    }

    private static long size(File f) {
        if (f.isFile()) return f.length();
        long n = 0;
        File[] k = f.listFiles();
        if (k != null) for (File x : k) n += size(x);
        return n;
    }

    private static void deleteAll(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) deleteAll(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    // ------------------------------------------------------------------ the internet

    static String text(String url) throws IOException {
        return new String(bytes(url), StandardCharsets.UTF_8);
    }

    static byte[] bytes(String url) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Referer", SITE + "/");
            try {
                int code = c.getResponseCode();
                if (code == 404) throw new IOException("not found");
                if (code >= 400) throw new IOException("the e-paper answered " + code);
                try (InputStream in = c.getInputStream()) {
                    return readAll(in);
                }
            } catch (IOException e) {
                last = e;
                if ("not found".equals(e.getMessage())) throw e;
                try { Thread.sleep(800L * (attempt + 1)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            } finally {
                c.disconnect();
            }
        }
        throw last != null ? last : new IOException("no answer");
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = i.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    static List<String> editionNames() {
        List<String> l = new ArrayList<>();
        for (Edition e : EDITIONS) l.add(e.name);
        return l;
    }
}
