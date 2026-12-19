package com.shivarghya.worldnewspaper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The daily job: read every feed, throw away politics and other unwanted news, pick the best stories
 * for each topic, read each article, keep only its useful part, and save it under its date.
 */
final class Fetcher {
    private Fetcher() {}

    static volatile boolean running;
    static volatile boolean cancel;
    static volatile String status = "";
    /** How far the collection is, 0–100 (shown inside the ↻ icon while it works). */
    static volatile int progress = 0;
    private static final Object LOCK = new Object();

    private static final long HOUR = 3600_000L;

    /** One possible story. */
    private static final class Cand {
        String topic, title, source, desc = "", content = "", link, ukey;
        long time;
        double rank;
        List<String> points = new ArrayList<>();
        List<String> raw = new ArrayList<>();      // every line from every newspaper, before joining
        String gk = "";
        String text = "";
        boolean ai, drop;
        /** Other newspapers' reports of the same story: their extra facts are merged into one complete story. */
        final List<Cand> more = new ArrayList<>();
        /** Every outlet that reported this story (used to test that it is genuine). */
        final List<String> sources = new ArrayList<>();
        String checked = "";
        String grammar = "";
        /** Formulas and pictures found in the article and the other reports. */
        final List<String[]> math = new ArrayList<>();
        final List<String[]> pics = new ArrayList<>();
        final java.util.Set<String> mathSeen = new java.util.HashSet<>();
        final java.util.Set<String> picSeen = new java.util.HashSet<>();
    }

    /** Topics whose articles may print a law or formula (not incidents or sports). */
    static boolean mathTopic(String topic) {
        return !Topics.isPaper(topic) && !Topics.INCIDENT.equals(topic) && !Topics.SPORTS.equals(topic);
    }

    private static void collectMedia(Cand c, String html, String base) {
        Media.Found f = Media.find(html, base);
        if (mathTopic(c.topic)) {
            for (String[] m : f.math) {
                if (c.math.size() < Media.MAX_MATH && c.mathSeen.add(m[0].replaceAll("\\s+", ""))) c.math.add(m);
            }
        }
        for (String[] p : f.pics) {
            if (c.pics.size() < Media.MAX_PICS && c.picSeen.add(Media.picKey(p[0]))) c.pics.add(p);
        }
    }

    /** For a story saved before formulas and pictures were looked for: read its page once. {math, pics} */
    static String[] media(String link, String topic) {
        try {
            String real = link;
            if (Net.isGoogleNews(link)) {
                String r = Net.resolveGoogleNews(link);
                if (r == null) return null;
                real = r;
            }
            Net.Page p = Net.get(real, 3 << 20);
            Media.Found f = Media.find(p.text, p.url);
            return new String[]{mathTopic(topic) ? Media.join(f.math) : Media.NONE, Media.join(f.pics)};      // pictures are checked by the caller
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** How long one saved story may be (characters): enough for the whole incident. */
    private static final int STORY_MAX = 5200;
    private static final int MAIN_MAX = 3800;

    /** @return how many news were saved, or -1 if a fetch was already running. */
    static int run(Context ctx) {
        synchronized (LOCK) {
            if (running) return -1;
            running = true;
            cancel = false;
            progress = 1;
        }
        try {
            return doRun(ctx.getApplicationContext());
        } catch (RuntimeException e) {
            new Prefs(ctx).setLast(new Prefs(ctx).lastDay(), System.currentTimeMillis(), 0,
                    "Something went wrong: " + e.getClass().getSimpleName());
            return 0;
        } finally {
            status = "";
            progress = 100;
            running = false;
        }
    }

    /** True when today's news has not been collected yet and the chosen time has passed. */
    static boolean dueToday(Prefs pr) {
        // (when phone and PC share one diary, the device that collects first sets the day for both)
        if (Db.today().equals(pr.lastDay())) return false;
        Calendar c = Calendar.getInstance();
        int nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        return nowMin >= pr.hour() * 60 + pr.minute();
    }

    // ================================================================== World Newspaper: whole newspapers

    /** One article of a newspaper, before it is read and saved. */
    private static final class Art {
        Cand c;
        String paper, section;
    }

    /** How long one article may be (characters): enough for a long newspaper article. */
    static final int ARTICLE_MAX = 40000;

    /**
     * The whole article, paragraph by paragraph, as the newspaper printed it (only links, "also read" lines, ads and
     * repeated paragraphs are taken out). Nothing is summarised.
     */
    static List<String> fullArticle(String title, List<String> paras) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int total = 0;
        for (String p : paras) {
            String c = Extract.clean(Extract.repair(p.trim()));
            if (c.isEmpty()) continue;
            String k = c.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
            if (k.length() < 12 || !seen.add(k)) continue;
            if (out.isEmpty() && k.equals(title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "") + "")) continue;
            if (total + c.length() > ARTICLE_MAX) break;
            out.add(c);
            total += c.length();
        }
        return out;
    }

    /** Reads one newspaper article again (when it was saved without its text). */
    static List<String> rereadFull(String link, String title, String topic) {
        Cand c = new Cand();
        c.link = link;
        c.title = title;
        c.topic = topic;
        return fullArticle(title, readParas(c));
    }

    /** Google News titles end in " - Publisher": the newspaper's own headline is the part before it. */
    private static String paperTitle(String t, Papers.Paper p) {
        int i = t.lastIndexOf(" - ");
        if (i > 15) t = t.substring(0, i).trim();
        return t;
    }

    private static int doRun(Context ctx) {
        Prefs pr = new Prefs(ctx);
        Db db = Db.get(ctx);
        long now = System.currentTimeMillis();
        boolean first = db.countAll() == 0;
        long maxAge = (first ? 30 : 48) * HOUR;
        long dayStart = startOfToday();

        List<Papers.Paper> papers = new ArrayList<>();
        for (Papers.Paper p : Papers.ALL) if (pr.topicOn(p.id)) papers.add(p);
        if (papers.isEmpty()) {
            pr.setLast(pr.lastDay(), now, 0, "No newspaper is switched on. Choose newspapers in Settings.");
            return 0;
        }

        // ---------------------------------------------------------- 1. every section of every newspaper
        int allFeeds = 0;
        for (Papers.Paper p : papers) allFeeds += Math.max(1, p.sections.length);
        int feeds = 0, failed = 0, papersRead = 0;
        List<List<Art>> perPaper = new ArrayList<>();
        for (Papers.Paper p : papers) {
            if (cancel) break;
            Set<String> keys = new HashSet<>();
            // one list per section, then taken in turns, so every section of the paper is in the day's paper
            List<List<Art>> bySection = new ArrayList<>();
            int ok = 0;
            for (String[] sec : p.sections) {
                if (cancel) break;
                feeds++;
                status = "Opening " + p.shortName + " \u2022 " + sec[0] + "\u2026";
                progress = 2 + 28 * feeds / Math.max(1, allFeeds);
                List<Art> got = readFeed(p, sec[0], sec[1], false, maxAge, now, keys, db);
                if (got == null) { failed++; continue; }
                ok++;
                bySection.add(got);
            }
            if (ok == 0 && !cancel) {
                // the paper has no feeds of its own, or they could not be read: everything it published today
                if (p.sections.length == 0) feeds++;
                status = "Opening " + p.shortName + "\u2026";
                List<Art> got = readFeed(p, "Latest", Topics.paperSearch(p), true, maxAge, now, keys, db);
                if (got != null) bySection.add(got);
                else failed++;
            }
            if (!bySection.isEmpty()) papersRead++;
            List<Art> mixed = new ArrayList<>();
            boolean more = true;
            for (int i = 0; more; i++) {
                more = false;
                for (List<Art> s : bySection) {
                    if (i < s.size()) {
                        mixed.add(s.get(i));
                        more = true;
                    }
                }
            }
            int room = Math.max(0, pr.maxPerTopic() - db.savedSince(p.id, dayStart));
            perPaper.add(mixed.size() > room ? new ArrayList<>(mixed.subList(0, room)) : mixed);
        }

        // ---------------------------------------------------------- 2. read every article, with its pictures
        List<Art> todo = new ArrayList<>();
        boolean more = true;
        for (int i = 0; more; i++) {          // the papers in turns, so each paper's first pages come first
            more = false;
            for (List<Art> l : perPaper) {
                if (i < l.size()) {
                    todo.add(l.get(i));
                    more = true;
                }
            }
        }
        AtomicInteger done = new AtomicInteger(), saved = new AtomicInteger();
        List<String> heads = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(4);
        int total = Math.max(1, todo.size());
        for (Art a : todo) {
            pool.execute(() -> {
                if (cancel) return;
                try {
                    Cand c = a.c;
                    List<String> paras = readParas(c);
                    List<String> lines = fullArticle(c.title, paras);
                    String note = a.section;
                    if (lines.isEmpty()) {
                        String d = Extract.clean(c.desc);
                        if (!d.isEmpty()) lines.add(d);
                    }
                    if (!lines.isEmpty()) {
                        int len = 0;
                        for (String l : lines) len += l.length();
                        if (len < 500) note = a.section + " \u2022 the newspaper gives only this part for free";
                        Db.News n = new Db.News();
                        n.ukey = c.ukey;
                        n.day = Db.dayOf(c.time);
                        n.time = c.time;
                        n.saved = System.currentTimeMillis();
                        n.topic = a.paper;
                        n.title = c.title;
                        n.source = c.source;
                        n.link = c.link;
                        n.points = String.join("\n", lines);
                        n.checked = note;
                        n.grammar = "-";
                        n.math = Media.NONE;
                        n.pics = Media.join(Media.keepPics(c.pics, c.title, String.join(" ", lines)));
                        boolean in;
                        synchronized (db) {
                            in = db.insert(n);
                        }
                        if (in) {
                            saved.incrementAndGet();
                            if (heads.size() < 3) heads.add(Topics.emoji(a.paper) + " " + c.title);
                        }
                    }
                } catch (RuntimeException ignored) {
                    // one article that can't be read never stops the rest
                }
                int d = done.incrementAndGet();
                status = "Reading articles " + d + " of " + todo.size() + "\u2026";
                progress = 30 + 68 * d / total;
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(40, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        progress = 99;
        db.cleanup(pr.keepDays());
        if (!cancel) {
            try {
                Meanings.fillNow(ctx, null);
            } catch (RuntimeException ignored) {
                // tried again later
            }
        }

        String note = "";
        boolean worked = feeds > 0 && failed < feeds;
        if (!worked) note = "Could not reach the newspapers. Check the internet; it will try again.";
        else if (failed > 0) note = papersRead + " of " + papers.size() + " newspapers opened (" + failed + " sections did not answer).";
        if (cancel) note = "Stopped before finishing; it will try again.";
        String day = worked && !cancel ? Db.today() : pr.lastDay();
        pr.setLast(day, System.currentTimeMillis(), saved.get(), note);
        pr.setMetaDirty(true);      // tell the other device that the papers were collected
        if (saved.get() > 0 && pr.notifyOn()) notifyDone(ctx, saved.get(), heads);
        return saved.get();
    }

    /** The articles in one section of a newspaper (null when the feed could not be read). */
    private static List<Art> readFeed(Papers.Paper p, String section, String url, boolean google, long maxAge, long now,
                                      Set<String> keys, Db db) {
        List<Rss.Entry> entries;
        try {
            entries = Rss.parse(Net.get(url, 4 << 20).text);
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (entries.isEmpty()) return null;
        List<Art> out = new ArrayList<>();
        int idx = 0;
        for (Rss.Entry e : entries) {
            idx++;
            String title = Html.clean(google ? paperTitle(e.title, p) : e.title).trim();
            if (title.length() < 8 || e.link.isEmpty()) continue;
            long t = e.time > 0 ? e.time : now - idx * 60_000L;     // no date: keep the paper's order
            if (t > now + HOUR) t = now;
            if (now - t > maxAge) continue;
            String k = key(title);
            if (k.isEmpty() || !keys.add(k)) continue;              // the same article in two sections
            String ukey = "p:" + p.id + ":" + k;
            if (db.has(ukey)) continue;
            Cand c = new Cand();
            c.title = title;
            c.link = e.link;
            c.desc = Html.text(e.desc);
            c.content = e.content;
            c.time = t;
            c.topic = p.id;
            c.source = p.name;
            c.ukey = ukey;
            Art a = new Art();
            a.c = c;
            a.paper = p.id;
            a.section = section;
            out.add(a);
        }
        return out;
    }

    private static int oldDoRun(Context ctx) {
        Prefs pr = new Prefs(ctx);
        Db db = Db.get(ctx);
        Filter filter = pr.filter();
        // The Sports section's own stories are not blocked as "sports" (or for words like "fans")
        Filter sportsFilter = pr.filter();
        sportsFilter.blockSports = false;
        sportsFilter.blockEntertainment = false;
        long now = System.currentTimeMillis();
        boolean first = db.countAll() == 0;
        long maxAge = (first ? 72 : 48) * HOUR;

        List<String> topics = new ArrayList<>();
        for (String t : Topics.COLLECT) {
            if (!pr.topicOn(t)) continue;
            if (t.equals(Topics.MINE) && Topics.myQuery(pr.myWords()).isEmpty()) continue;
            topics.add(t);
        }

        // ---------------------------------------------------------- 1. read the feeds
        int allSources = 0;
        for (String topic : topics) allSources += Topics.sources(topic, pr.bengal(), pr.myWords()).size();
        allSources = Math.max(1, allSources);
        Map<String, List<Cand>> byTopic = new LinkedHashMap<>();
        for (String t : topics) byTopic.put(t, new ArrayList<>());
        int sources = 0, failed = 0, politics = 0, otherBlocked = 0;
        for (String topic : topics) {
            for (Topics.Source src : Topics.sources(topic, pr.bengal(), pr.myWords())) {
                if (cancel) break;
                sources++;
                status = "Reading " + src.name + " • " + Topics.shortName(topic) + "…";
                progress = 2 + 33 * sources / allSources;
                List<Rss.Entry> entries;
                try {
                    entries = Rss.parse(Net.get(src.url, 3 << 20).text);
                } catch (IOException | RuntimeException e) {
                    failed++;
                    continue;
                }
                int idx = 0;
                for (Rss.Entry e : entries) {
                    idx++;
                    Cand c = new Cand();
                    c.title = e.title;
                    c.source = e.source.isEmpty() ? src.name : e.source;
                    if (src.google) {
                        int dash = c.title.lastIndexOf(" - ");
                        if (dash > 20 && c.title.length() - dash < 60) {
                            if (e.source.isEmpty()) c.source = c.title.substring(dash + 3).trim();
                            c.title = c.title.substring(0, dash).trim();
                        }
                    } else {
                        c.desc = Html.text(e.desc);
                        c.content = e.content;
                    }
                    c.link = e.link;
                    c.time = e.time == 0 ? now : Math.min(e.time, now);
                    if (now - c.time > maxAge) continue;

                    if (Verify.redFlag(c.title)) {
                        otherBlocked++;
                        continue;
                    }
                    String why = (topic.equals(Topics.SPORTS) ? sportsFilter : filter).blockReason(c.title, c.desc);
                    if (why != null) {
                        if (why.equals("politics")) politics++; else otherBlocked++;
                        continue;
                    }
                    String t = topic;
                    if (!src.google && !topic.equals(Topics.MINE)) {
                        t = Topics.classify(c.title, c.desc, src.topic);
                        if (!byTopic.containsKey(t)) t = src.topic;
                    }
                    if ((t.equals(Topics.INCIDENT) || t.equals(Topics.KOLKATA)) && !Topics.KW_INCIDENT.matcher(c.title).find()) continue;
                    // a Kolkata / West Bengal incident goes to the Kolkata topic (when it is switched on)
                    if (t.equals(Topics.INCIDENT) && byTopic.containsKey(Topics.KOLKATA)
                            && Topics.KW_BENGAL.matcher(c.title + " " + c.desc).find()) t = Topics.KOLKATA;
                    if (t.equals(Topics.KOLKATA) && !Topics.KW_BENGAL.matcher(c.title + " " + c.desc).find()) t = Topics.INCIDENT;
                    if (!byTopic.containsKey(t)) continue;
                    c.topic = t;
                    c.ukey = key(c.title);
                    if (db.has(c.ukey)) continue;

                    c.rank = src.google ? 10 - Math.min(idx, 16) * 0.5 : 7 - Math.min(idx, 25) * 0.2;
                    if (Topics.INDIA.matcher(c.title).find()) c.rank += 3;
                    if (!c.content.isEmpty()) c.rank += 0.5;
                    List<Cand> list = byTopic.get(t);
                    if (list != null) list.add(c);
                }
            }
        }

        // ---------------------------------------------------------- 2. group reports of the same story, test it, pick the best
        List<Filter.Sig> seen = new ArrayList<>();
        for (String old : db.titlesSince(Db.daysAgo(4))) seen.add(new Filter.Sig(old));
        List<Cand> all = new ArrayList<>();
        for (List<Cand> list : byTopic.values()) {
            Collections.sort(list, (a, b) -> Double.compare(b.rank, a.rank));
            all.addAll(list);
        }
        List<Cand> stories = new ArrayList<>();
        List<Filter.Sig> storyWords = new ArrayList<>();
        // Today's saved stories: a new report of the SAME incident (same names and places) brings its new facts into
        // that one story instead of being skipped — so a story that develops through the day stays complete.
        List<Db.News> todays = new ArrayList<>();
        List<Filter.Sig> todaySigs = new ArrayList<>();
        for (Db.News n : db.list(null, null, false, 400)) {
            if (!n.day.equals(Db.today()) || Topics.RESEARCH.equals(n.topic)) continue;
            todays.add(n);
            todaySigs.add(new Filter.Sig(n.title));
        }
        Map<Long, List<Cand>> updates = new LinkedHashMap<>();
        for (Cand c : all) {
            Filter.Sig w = new Filter.Sig(c.title);
            int hit = -1;
            for (int k = 0; k < todaySigs.size(); k++) if (Filter.sameStory(w, todaySigs.get(k))) { hit = k; break; }
            if (hit >= 0) {
                Db.News n = todays.get(hit);
                List<Cand> ups = updates.get(n.id);
                if (ups == null) ups = new ArrayList<>();
                boolean known = n.source.toLowerCase(Locale.ROOT).contains(c.source.toLowerCase(Locale.ROOT));
                for (Cand u : ups) if (u.source.equalsIgnoreCase(c.source)) known = true;
                if (!known && ups.size() < 3 && Verify.trust(c.source) != Verify.UNKNOWN) {
                    ups.add(c);
                    updates.put(n.id, ups);
                }
                continue;
            }
            Cand same = null;
            for (int k = 0; k < storyWords.size(); k++) {
                if (Filter.sameStory(w, storyWords.get(k))) { same = stories.get(k); break; }
            }
            if (same != null) {
                // another outlet reported the same story: it confirms it, and its extra facts complete it
                boolean known = false;
                for (String src : same.sources) if (src.equalsIgnoreCase(c.source)) { known = true; break; }
                if (!known) {
                    same.sources.add(c.source);
                    if (same.more.size() < 2 && Verify.trust(c.source) != Verify.UNKNOWN) same.more.add(c);
                }
                continue;
            }
            boolean dup = false;
            for (Filter.Sig s : seen) if (Filter.similar(w, s)) { dup = true; break; }
            if (dup) continue;
            c.sources.add(c.source);
            stories.add(c);
            storyWords.add(w);
        }
        long dayStart = startOfToday();
        List<Cand> chosen = new ArrayList<>();
        int unconfirmed = 0;
        for (String topic : byTopic.keySet()) {
            int room = pr.maxPerTopic() - db.savedSince(topic, dayStart);
            // take a few extra: some will be dropped after reading the article
            int want = room + Math.min(3, room);
            for (Cand c : stories) {
                if (want <= 0) break;
                if (!c.topic.equals(topic)) continue;
                String checked = Verify.check(topic, c.sources);
                if (checked == null) {
                    unconfirmed++;     // not from a trusted source, or an incident only one outlet reported
                    continue;
                }
                c.checked = checked;
                chosen.add(c);
                want--;
            }
        }

        // ---------------------------------------------------------- 3. read each article, keep the useful part
        final int total = chosen.size();
        final AtomicInteger done = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        for (Cand c : chosen) {
            pool.execute(() -> {
                if (!cancel) readArticle(c, c.topic.equals(Topics.SPORTS) ? sportsFilter : filter);
                int dn = done.incrementAndGet();
                status = "Reading articles " + dn + " of " + total + "…";
                progress = 35 + 40 * dn / Math.max(1, total);
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(6, TimeUnit.MINUTES);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }

        // ---------------------------------------------------------- 3b. bring new facts into today's developing stories
        int updated = 0;
        int ui = 0;
        for (Map.Entry<Long, List<Cand>> e : updates.entrySet()) {
            if (cancel || updated >= 12) break;
            ui++;
            status = "Reading articles\u2026";
            Db.News n = db.anyOne(e.getKey());
            if (n == null || n.del != 0) continue;
            List<String> lines = new ArrayList<>(n.pointList());
            List<String> added = new ArrayList<>();
            List<String[]> pics = Media.split(n.pics), math = Media.split(n.math);
            String source = n.source;
            for (Cand c : e.getValue()) {
                List<String> paras = readParas(c);
                if (paras.isEmpty()) continue;
                Filter f = n.topic.equals(Topics.SPORTS) ? sportsFilter : filter;
                List<String> extra = Extract.story(c.title, paras, f, STORY_MAX, lines);
                if (extra.isEmpty()) continue;
                lines.addAll(extra);
                added.addAll(extra);
                if (!source.toLowerCase(Locale.ROOT).contains(c.source.toLowerCase(Locale.ROOT))) source = source + ", " + c.source;
                java.util.Set<String> pk = new java.util.HashSet<>();
                for (String[] x : pics) pk.add(Media.picKey(x[0]));
                for (String[] x : c.pics) if (pics.size() < Media.MAX_PICS && pk.add(Media.picKey(x[0]))) pics.add(x);
                if (mathTopic(n.topic)) for (String[] x : c.math) if (math.size() < Media.MAX_MATH) math.add(x);
            }
            if (added.isEmpty()) continue;
            String grammar = n.grammar;
            try {
                Grammar.Result g = Grammar.check(added);         // only the new lines need checking
                lines = lines.subList(0, lines.size() - added.size());
                lines = new ArrayList<>(lines);
                lines.addAll(g.lines);
                if (grammar.isEmpty()) grammar = g.note();
            } catch (IOException ignored) {
                // saved unchecked
            }
            lines = smooth(pr, n.title, lines);
            String checked = n.checked.replaceAll("\\s*\u2022?\\s*\uD83D\uDD04 Updated [^\u2022]*$", "").trim();
            db.updateStory(n.id, lines, source, checked, grammar,
                    Media.join(Media.keepPics(pics, n.title, String.join(" ", lines) + " " + n.gk)),
                    math.isEmpty() ? (n.math.isEmpty() ? "" : Media.NONE) : Media.join(math));
            updated++;
            sleep(1500);
        }

        // ---------------------------------------------------------- 4. optional Gemini check and clean points
        String note = "";
        String key = pr.geminiKey();
        if (!key.isEmpty() && !cancel) {
            List<Cand> todo = new ArrayList<>();
            for (Cand c : chosen) if (!c.drop && !c.text.isEmpty()) todo.add(c);
            for (int i = 0; i < todo.size() && !cancel; i += 3) {
                List<Cand> batch = todo.subList(i, Math.min(todo.size(), i + 3));
                List<Gemini.Article> arts = new ArrayList<>();
                for (int k = 0; k < batch.size(); k++) {
                    Cand c = batch.get(k);
                    arts.add(new Gemini.Article(k + 1, c.topic, c.title, c.source, c.text));
                }
                status = "Gemini is writing stories " + Math.min(todo.size(), i + 3) + " of " + todo.size() + "…";
                progress = 75 + 15 * Math.min(todo.size(), i + 3) / Math.max(1, todo.size());
                try {
                    String[] used = new String[1];
                    Map<Integer, Gemini.Result> res = Gemini.review(key, pr.model(), arts, used);
                    if (used[0] != null) pr.setModel(used[0]);
                    for (int k = 0; k < batch.size(); k++) {
                        Gemini.Result r = res.get(k + 1);
                        if (r == null) continue;
                        Cand c = batch.get(k);
                        if (!r.keep) {
                            c.drop = true;
                            continue;
                        }
                        if (!r.points.isEmpty()) {
                            c.points = r.points;
                            c.gk = r.gk;
                            c.ai = true;
                        }
                        if (r.topic != null && byTopic.containsKey(r.topic.toLowerCase(Locale.ROOT))
                                && !c.topic.equals(Topics.MINE)) {
                            c.topic = r.topic.toLowerCase(Locale.ROOT);
                        }
                    }
                } catch (Gemini.KeyProblem e) {
                    note = "Gemini key is not valid, so the phone's own summary was used.";
                    break;
                } catch (IOException e) {
                    note = "Gemini was busy, so the phone's own summary was used for some news.";
                }
                if (i + 3 < todo.size()) sleep(4000);    // stay inside the free limit
            }
        }

        // ---------------------------------------------------------- 4a. a story from several newspapers: one smooth story
        if (!pr.geminiKey().isEmpty()) {
            int smoothedCount = 0;
            for (Cand c : stories) {
                if (cancel || smoothedCount >= 8) break;
                if (c.drop || c.more.isEmpty() || c.raw.size() < 3) continue;
                c.points = smooth(pr, c.title, c.raw);
                c.ai = true;
                pr.setSmoothed(c.ukey);
                smoothedCount++;
                sleep(3000);       // stay inside Gemini's free limit
            }
        }

        // ---------------------------------------------------------- 4b. cross-check the English of every story
        {
            List<Cand> todo = new ArrayList<>();
            for (Cand c : chosen) if (!c.drop && c.points.size() >= 2) todo.add(c);
            int fails = 0;
            for (int i = 0; i < todo.size() && !cancel && fails < 3; i++) {
                Cand c = todo.get(i);
                status = "Checking grammar " + (i + 1) + " of " + todo.size() + "\u2026";
                progress = 90 + 8 * (i + 1) / Math.max(1, todo.size());
                try {
                    Grammar.Result g = Grammar.check(c.points);
                    c.points = g.lines;
                    c.grammar = g.note();
                    fails = 0;
                } catch (IOException e) {
                    fails++;      // checker busy or offline: the story is saved unchecked
                }
                if (i + 1 < todo.size()) sleep(3200);    // the free checker allows about 20 checks a minute
            }
        }

        // ---------------------------------------------------------- 5. save, date by date
        progress = 99;
        int saved = 0;
        Map<String, Integer> perTopic = new LinkedHashMap<>();
        List<String> heads = new ArrayList<>();
        for (Cand c : chosen) {
            if (c.drop) continue;
            // The app shows only the saved lines (no "open the article"), so a story needs real lines.
            if (c.points.size() < 2) continue;
            int already = perTopic.containsKey(c.topic) ? perTopic.get(c.topic) : 0;
            if (already + db.savedSince(c.topic, dayStart) >= pr.maxPerTopic()) continue;
            Db.News n = new Db.News();
            n.ukey = c.ukey;
            n.day = Db.dayOf(c.time);
            n.time = c.time;
            n.saved = System.currentTimeMillis();
            n.topic = c.topic;
            n.title = c.title;
            n.source = c.source;
            n.link = c.link;
            n.points = String.join("\n", c.points);
            n.gk = c.gk;
            n.ai = c.ai;
            n.checked = c.checked;
            n.grammar = c.grammar;
            n.math = Media.join(c.math);
            n.pics = Media.join(Media.keepPics(c.pics, c.title, String.join(" ", c.points) + " " + c.gk));
            if (db.insert(n)) {
                saved++;
                perTopic.put(c.topic, already + 1);
                if (heads.size() < 3) heads.add(Topics.emoji(c.topic) + " " + c.title);
            }
        }
        db.cleanup(pr.keepDays());
        // words saved before their meaning came (also on the PC, arriving by sync): finish them now
        if (!cancel) {
            try {
                Meanings.fillNow(ctx, null);
            } catch (RuntimeException ignored) {
                // tried again later
            }
        }
        if (!cancel) {
            status = "Reading articles\u2026";
            try {
                Merge.sameDay(ctx, db, Db.today());       // one story per incident: same-event reports are joined
            } catch (RuntimeException ignored) {
                // never let joining stop the collection
            }
        }

        boolean worked = sources > 0 && failed < sources;
        if (!worked) note = "Could not reach the news sites. Check the internet; it will try again.";
        else if (note.isEmpty() && failed > 0) note = failed + " of " + sources + " sources did not answer.";
        if (cancel) note = "Stopped before finishing; it will try again.";
        String day = worked && !cancel ? Db.today() : pr.lastDay();
        if (politics > 0) note = (note.isEmpty() ? "" : note + " ") + politics + " political stories skipped.";
        if (unconfirmed > 0) note = (note.isEmpty() ? "" : note + " ") + unconfirmed + " unconfirmed stories not saved.";
        pr.setLast(day, System.currentTimeMillis(), saved, note);
        pr.setMetaDirty(true);      // tell the other device that news was collected

        if (saved > 0 && pr.notifyOn()) notifyDone(ctx, saved, heads);
        return saved;
    }

    // ================================================================== the news of a past date (📅 calendar)

    /** One headline found for a past date, shown with a tick box; nothing is saved until you choose. */
    static final class DayFound {
        final String topic, title, source;

        DayFound(String topic, String title, String source) {
            this.topic = topic;
            this.title = title;
            this.source = source;
        }
    }

    private static List<Cand> dayCands = new ArrayList<>();
    private static String dayFoundFor = "";

    /** The day after "yyyy-MM-dd". */
    static String nextDay(String day) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTime(f.parse(day));
            c.add(java.util.Calendar.DAY_OF_YEAR, 1);
            return f.format(c.getTime());
        } catch (java.text.ParseException e) {
            return day;
        }
    }

    /**
     * Finds the news of one past date: the same searches as the daily collection (your topics, the same filters and
     * the same "is it genuine" test), limited to that date. Only headlines: nothing is read or saved yet.
     */
    static List<DayFound> findDay(Context ctx, String day, Progress p) throws IOException {
        Prefs pr = new Prefs(ctx);
        Db db = Db.get(ctx);
        Filter filter = pr.filter();
        Filter sportsFilter = pr.filter();
        sportsFilter.blockSports = false;
        sportsFilter.blockEntertainment = false;
        String range = "+after%3A" + day + "+before%3A" + nextDay(day);
        Map<String, List<Cand>> byTopic = new LinkedHashMap<>();
        int sources = 0, failed = 0;
        for (String topic : Topics.COLLECT) {
            if (!pr.topicOn(topic)) continue;
            if (topic.equals(Topics.MINE) && Topics.myQuery(pr.myWords()).isEmpty()) continue;
            List<Cand> list = new ArrayList<>();
            byTopic.put(topic, list);
            for (Topics.Source src : Topics.sources(topic, pr.bengal(), pr.myWords())) {
                if (!src.google) continue;                  // newspapers' own feeds only have today's stories
                sources++;
                p.say("Searching " + Topics.shortName(topic) + " news of " + Db.prettyDay(day) + "\u2026");
                List<Rss.Entry> entries;
                try {
                    entries = Rss.parse(Net.get(src.url.replace("+when%3A2d", range), 3 << 20).text);
                } catch (IOException | RuntimeException e) {
                    failed++;
                    continue;
                }
                int idx = 0;
                for (Rss.Entry e : entries) {
                    idx++;
                    Cand c = new Cand();
                    c.title = e.title;
                    c.source = e.source;
                    int dash = c.title.lastIndexOf(" - ");
                    if (dash > 20 && c.title.length() - dash < 60) {
                        if (c.source.isEmpty()) c.source = c.title.substring(dash + 3).trim();
                        c.title = c.title.substring(0, dash).trim();
                    }
                    if (c.source.isEmpty()) c.source = "Google News";
                    c.link = e.link;
                    c.time = e.time;
                    if (c.time != 0 && !Db.dayOf(c.time).equals(day)) continue;     // another date
                    if (c.time == 0) c.time = startOf(day) + 12 * HOUR;
                    if (Verify.redFlag(c.title)) continue;
                    if ((topic.equals(Topics.SPORTS) ? sportsFilter : filter).blockReason(c.title, "") != null) continue;
                    if (topic.equals(Topics.INCIDENT) && !Topics.KW_INCIDENT.matcher(c.title).find()) continue;
                    c.topic = topic;
                    c.ukey = key(c.title);
                    if (db.has(c.ukey)) continue;
                    c.rank = 10 - Math.min(idx, 16) * 0.5 + (Topics.INDIA.matcher(c.title).find() ? 3 : 0);
                    list.add(c);
                }
            }
        }
        if (sources > 0 && failed == sources) throw new IOException("Could not reach the news. Check the internet and try again.");

        // same story from several newspapers: one item (they confirm it and complete it)
        List<Cand> all = new ArrayList<>();
        for (List<Cand> list : byTopic.values()) {
            Collections.sort(list, (a, b) -> Double.compare(b.rank, a.rank));
            all.addAll(list);
        }
        List<Cand> stories = new ArrayList<>();
        List<Filter.Sig> sigs = new ArrayList<>();
        for (Cand c : all) {
            Filter.Sig w = new Filter.Sig(c.title);
            Cand same = null;
            for (int k = 0; k < sigs.size(); k++) if (Filter.sameStory(w, sigs.get(k))) { same = stories.get(k); break; }
            if (same != null) {
                boolean known = false;
                for (String s : same.sources) if (s.equalsIgnoreCase(c.source)) { known = true; break; }
                if (!known) {
                    same.sources.add(c.source);
                    if (same.more.size() < 2 && Verify.trust(c.source) != Verify.UNKNOWN) same.more.add(c);
                }
                continue;
            }
            c.sources.add(c.source);
            stories.add(c);
            sigs.add(w);
        }
        List<Cand> chosen = new ArrayList<>();
        Map<String, Integer> per = new java.util.HashMap<>();
        for (Cand c : stories) {
            int n = per.containsKey(c.topic) ? per.get(c.topic) : 0;
            if (n >= pr.maxPerTopic()) continue;
            String checked = Verify.check(c.topic, c.sources);
            if (checked == null) continue;                  // not confirmed by trusted newspapers
            c.checked = checked;
            chosen.add(c);
            per.put(c.topic, n + 1);
        }
        dayCands = chosen;
        dayFoundFor = day;
        List<DayFound> out = new ArrayList<>();
        for (Cand c : chosen) out.add(new DayFound(c.topic, c.title, c.source));
        return out;
    }

    /** Reads and saves only the headlines you ticked (by their place in findDay's list). @return how many were saved */
    static int saveDay(Context ctx, String day, List<Integer> picked, Progress p) {
        if (!day.equals(dayFoundFor)) return 0;
        Prefs pr = new Prefs(ctx);
        Db db = Db.get(ctx);
        Filter filter = pr.filter();
        Filter sportsFilter = pr.filter();
        sportsFilter.blockSports = false;
        sportsFilter.blockEntertainment = false;
        List<Cand> todo = new ArrayList<>();
        for (int i : picked) if (i >= 0 && i < dayCands.size()) todo.add(dayCands.get(i));
        final AtomicInteger done = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        for (Cand c : todo) {
            pool.execute(() -> {
                readArticle(c, c.topic.equals(Topics.SPORTS) ? sportsFilter : filter);
                p.say("Reading articles " + done.incrementAndGet() + " of " + todo.size() + "\u2026");
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(6, TimeUnit.MINUTES);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        String key = pr.geminiKey();
        if (!key.isEmpty()) {
            List<Cand> ok = new ArrayList<>();
            for (Cand c : todo) if (!c.drop && !c.text.isEmpty()) ok.add(c);
            for (int i = 0; i < ok.size(); i += 3) {
                List<Cand> batch = ok.subList(i, Math.min(ok.size(), i + 3));
                List<Gemini.Article> arts = new ArrayList<>();
                for (int k = 0; k < batch.size(); k++) {
                    Cand c = batch.get(k);
                    arts.add(new Gemini.Article(k + 1, c.topic, c.title, c.source, c.text));
                }
                p.say("Gemini is writing stories " + Math.min(ok.size(), i + 3) + " of " + ok.size() + "\u2026");
                try {
                    String[] used = new String[1];
                    Map<Integer, Gemini.Result> res = Gemini.review(key, pr.model(), arts, used);
                    if (used[0] != null) pr.setModel(used[0]);
                    for (int k = 0; k < batch.size(); k++) {
                        Gemini.Result r = res.get(k + 1);
                        if (r != null && r.points.size() >= 2) {
                            batch.get(k).points = r.points;
                            batch.get(k).gk = r.gk;
                            batch.get(k).ai = true;
                        }
                    }
                } catch (IOException e) {
                    break;            // the phone's own stories are used
                }
                if (i + 3 < ok.size()) sleep(4000);
            }
        }
        int saved = 0, fails = 0, n = 0;
        for (Cand c : todo) {
            n++;
            if (c.drop || c.points.size() < 2) continue;
            if (fails < 3) {
                p.say("Checking grammar " + n + " of " + todo.size() + "\u2026");
                try {
                    Grammar.Result g = Grammar.check(c.points);
                    c.points = g.lines;
                    c.grammar = g.note();
                    fails = 0;
                } catch (IOException e) {
                    fails++;
                }
            }
            Db.News x = new Db.News();
            x.ukey = c.ukey;
            x.day = day;
            x.time = c.time;
            x.saved = System.currentTimeMillis();
            x.topic = c.topic;
            x.title = c.title;
            x.source = c.source;
            x.link = c.link;
            x.points = String.join("\n", c.points);
            x.gk = c.gk;
            x.ai = c.ai;
            x.checked = c.checked;
            x.grammar = c.grammar;
            x.math = Media.join(c.math);
            x.pics = Media.join(Media.keepPics(c.pics, c.title, String.join(" ", c.points) + " " + c.gk));
            if (db.insert(x)) saved++;
            if (fails < 3) sleep(3200);        // the free grammar checker allows about 20 checks a minute
        }
        dayCands = new ArrayList<>();
        dayFoundFor = "";
        return saved;
    }

    private static long startOf(String day) {
        try {
            return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(day).getTime();
        } catch (java.text.ParseException e) {
            return System.currentTimeMillis();
        }
    }

    // ================================================================== research a topic on request

    interface Progress {
        void say(String s);
    }

    /**
     * Research: finds the best news reports on what you typed (no date limit), reads them, joins their facts into one
     * story with the articles' real photos and any formulas, and saves it under 🔎 Research (it syncs like any
     * story). Nothing is filtered out except adverts and junk: you asked for this topic.
     * @return the saved story's id
     */
    static long research(Context ctx, String query, Progress p) throws IOException {
        Prefs pr = new Prefs(ctx);
        Db db = Db.get(ctx);
        query = query.trim().replaceAll("\\s+", " ");
        if (query.length() < 3) throw new IOException("Write a little more about what to research.");
        p.say("Searching the news for \u201C" + query + "\u201D\u2026");
        List<Rss.Entry> entries = Rss.parse(Net.get(Topics.gnewsAny(query), 3 << 20).text);
        List<Cand> found = new ArrayList<>();
        java.util.Set<String> outlets = new java.util.HashSet<>();
        for (Rss.Entry e : entries) {
            Cand c = new Cand();
            c.title = e.title;
            c.source = e.source;
            int dash = c.title.lastIndexOf(" - ");
            if (dash > 20 && c.title.length() - dash < 60) {
                if (c.source.isEmpty()) c.source = c.title.substring(dash + 3).trim();
                c.title = c.title.substring(0, dash).trim();
            }
            if (c.source.isEmpty()) c.source = "Google News";
            if (Verify.redFlag(c.title)) continue;              // fact-checks, viral claims
            if (!outlets.add(c.source.toLowerCase(Locale.ROOT))) continue;   // one report per newspaper
            c.link = e.link;
            c.time = e.time == 0 ? System.currentTimeMillis() : e.time;
            c.topic = Topics.RESEARCH;
            found.add(c);
            if (found.size() >= 6) break;
        }
        if (found.isEmpty()) throw new IOException("No news found for \u201C" + query + "\u201D. Try other words.");

        // the main report, plus up to three more from other newspapers to complete the story
        Filter loose = new Filter();
        loose.blockSports = false;
        loose.blockEntertainment = false;
        loose.blockBusiness = false;
        loose.blockCrime = false;
        Cand main = null;
        StringBuilder text = new StringBuilder();
        int tried = 0;
        for (Cand c : found) {
            tried++;
            p.say("Reading " + c.source + " (" + tried + " of " + found.size() + ")\u2026");
            List<String> paras = readParas(c);
            if (paras.isEmpty()) continue;
            if (main == null) {
                main = c;
                main.points = Extract.story(c.title, paras, loose, STORY_MAX, null);
                text.append(joined(paras));
                if (main.points.isEmpty()) main = null;
                continue;
            }
            List<String> extra = Extract.story(c.title, paras, loose, STORY_MAX, main.points);
            main.points.addAll(extra);
            for (String[] x : c.math) if (main.math.size() < Media.MAX_MATH && main.mathSeen.add(x[0].replaceAll("\\s+", ""))) main.math.add(x);
            for (String[] x : c.pics) if (main.pics.size() < Media.MAX_PICS && main.picSeen.add(Media.picKey(x[0]))) main.pics.add(x);
            if (!extra.isEmpty() && !main.source.contains(c.source)) main.source = main.source + ", " + c.source;
            text.append("\n\n[Another report, ").append(c.source).append("]\n").append(joined(paras));
            if (main.points.size() >= 18 || text.length() > 14000) break;
        }
        if (main == null) throw new IOException("The newspapers for this topic could not be read. Try again or use other words.");
        main.text = text.length() > 14000 ? text.substring(0, 14000) : text.toString();

        // Gemini (if you added a key) writes it as one clear story and a "Remember" line
        String key = pr.geminiKey();
        if (!key.isEmpty()) {
            p.say("Gemini is writing the story\u2026");
            try {
                List<Gemini.Article> arts = new ArrayList<>();
                arts.add(new Gemini.Article(1, Topics.SCIENCE, main.title, main.source, main.text));
                String[] used = new String[1];
                Map<Integer, Gemini.Result> res = Gemini.review(key, pr.model(), arts, used);
                if (used[0] != null) pr.setModel(used[0]);
                Gemini.Result r = res.get(1);
                if (r != null && r.points.size() >= 2) {
                    main.points = r.points;
                    main.gk = r.gk;
                    main.ai = true;
                }
            } catch (IOException ignored) {
                // the phone's own story is used
            }
        }
        if (main.points.size() >= 2) {
            p.say("Checking grammar\u2026");
            try {
                Grammar.Result g = Grammar.check(main.points);
                main.points = g.lines;
                main.grammar = g.note();
            } catch (IOException ignored) {
                // saved unchecked
            }
        }

        p.say("Saving\u2026");
        Db.News n = new Db.News();
        n.ukey = key("research " + System.currentTimeMillis() + " " + query);
        n.time = System.currentTimeMillis();
        n.day = Db.today();
        n.saved = n.time;
        n.topic = Topics.RESEARCH;
        n.title = main.title;
        n.source = main.source;
        n.link = main.link;
        n.points = String.join("\n", main.points);
        n.gk = main.gk;
        n.ai = main.ai;
        n.checked = "\uD83D\uDD0E Research: " + query;
        n.grammar = main.grammar;
        n.math = Media.join(main.math);
        n.pics = Media.join(Media.keepPics(main.pics, main.title + " " + query, String.join(" ", main.points) + " " + main.gk));
        if (!db.insert(n)) throw new IOException("Could not save the research.");
        return db.idOf(n.ukey);
    }

    /**
     * Reads a saved story's article again and rebuilds its lines (used when a story has lost its lines, e.g. a story
     * deleted with an older version and then restored). Returns an empty list if the page can't be read.
     */
    static List<String> reread(String link, String title, String topic, Filter filter) {
        Cand c = new Cand();
        c.link = link;
        c.title = title;
        c.topic = topic;
        List<String> paras = readParas(c);
        if (paras.isEmpty()) return new ArrayList<>();
        return Extract.story(title, paras, filter, MAIN_MAX, null);
    }

    /** The paragraphs of one report (feed text, or the newspaper page). */
    private static List<String> readParas(Cand c) {
        List<String> paras = new ArrayList<>();
        if (!c.content.isEmpty()) {
            paras = Extract.paragraphs(c.content);
            collectMedia(c, c.content, c.link);
        }
        if (Net.isGoogleNews(c.link)) {
            String real = Net.resolveGoogleNews(c.link);
            if (real != null) c.link = real;
        }
        boolean needText = joined(paras).length() < 600;
        // the page is also read for its pictures (and formulas) when the feed gave none
        boolean needMedia = c.pics.isEmpty() || (mathTopic(c.topic) && c.math.isEmpty() && !c.content.isEmpty());
        if ((needText || needMedia) && !Net.isGoogleNews(c.link)) {
            try {
                Net.Page p = Net.get(c.link, 3 << 20);
                collectMedia(c, p.text, p.url);
                if (needText) {
                    List<String> got = Extract.paragraphs(p.text);
                    if (joined(got).length() > joined(paras).length()) paras = got;
                }
            } catch (IOException | RuntimeException ignored) {
                // keep what we have
            }
        }
        if (paras.isEmpty() && c.desc.length() > 80) paras.add(c.desc);
        return paras;
    }

    /**
     * Reads the article and keeps the whole story (every factual line), then adds the new facts from up to two
     * other newspapers' reports of the same story, so the incident is covered completely.
     */
    private static void readArticle(Cand c, Filter filter) {
        List<String> paras = readParas(c);

        // An article that is mostly politics (even with a harmless headline) is dropped.
        int checked = 0, bad = 0;
        for (String p : paras) {
            for (String s : Extract.sentences(p)) {
                if (checked >= 20) break;
                checked++;
                if (Filter.strongPolitics(s) || Filter.softPolitics(s) >= 2) bad++;
            }
        }
        double limit = c.topic.equals(Topics.INCIDENT) ? 0.6 : 0.45;
        if (checked >= 5 && bad > checked * limit) {
            c.drop = true;
            return;
        }

        // warning signs in the opening lines (a fact-check, a viral claim, a rumour): not genuine news
        String opening = joined(paras);
        if (Verify.redFlag(opening.length() > 700 ? opening.substring(0, 700) : opening)) {
            c.drop = true;
            return;
        }

        StringBuilder text = new StringBuilder(joined(paras));
        c.points = Extract.story(c.title, paras, filter, MAIN_MAX, null);
        for (Cand m : c.more) {
            if (cancel) break;
            List<String> mp = readParas(m);
            for (String[] x : m.math) if (c.math.size() < Media.MAX_MATH && c.mathSeen.add(x[0].replaceAll("\\s+", ""))) c.math.add(x);
            for (String[] x : m.pics) if (c.pics.size() < Media.MAX_PICS && c.picSeen.add(Media.picKey(x[0]))) c.pics.add(x);
            if (mp.isEmpty()) continue;
            List<String> extra = Extract.story(m.title, mp, filter, STORY_MAX, c.points);
            c.points.addAll(extra);
            if (!extra.isEmpty() && !c.source.contains(m.source)) c.source = c.source + ", " + m.source;
            text.append("\n\n[Another report, ").append(m.source).append("]\n").append(joined(mp));
        }
        c.raw = new ArrayList<>(c.points);
        if (!c.more.isEmpty() && c.points.size() > 2) c.points = Extract.tighten(c.title, c.points);
        c.text = text.length() > 14000 ? text.substring(0, 14000) : text.toString();
        if (c.points.isEmpty() && c.desc.length() > 60 && filter.sentenceOk(c.desc)) {
            c.points.add(c.desc.length() > 400 ? c.desc.substring(0, 400) + "\u2026" : c.desc);
        }
    }

    /**
     * A story joined from several reports, made into one smooth story: each fact once, lines that are not about it
     * left out. With a Gemini key Gemini writes it (checked: no new numbers, nearly all facts kept); otherwise, or if
     * Gemini's version fails the check, the repeated lines are simply dropped.
     */
    static List<String> smooth(Prefs pr, String title, List<String> lines) {
        List<String> tight = Extract.tighten(title, lines);
        String key = pr.geminiKey();
        if (key.isEmpty() || lines.size() < 3) return tight;
        for (int attempt = 0; attempt < 2; attempt++) {
            List<String> g = smoothOnce(pr, key, title, lines, tight);
            if (g != null) return g;
        }
        return tight;
    }

    /** Gemini's story from all the reports, or null if it added a number or left out facts. */
    private static List<String> smoothOnce(Prefs pr, String key, String title, List<String> lines, List<String> tight) {
        try {
            List<String> g = Gemini.story(key, pr.model(), title, lines);
            List<String> clean = new ArrayList<>();
            for (String s : g) {
                String c = Extract.clean(s);
                if (!c.isEmpty()) clean.add(c);
            }
            if (clean.size() < 2) return null;
            Set<String> in = new HashSet<>(), all = new HashSet<>(Extract.facts(title)), out = new HashSet<>();
            for (String s : tight) in.addAll(Extract.facts(s));        // the story's own facts (not "related news" lines)
            for (String s : lines) all.addAll(Extract.facts(s));
            for (String s : clean) out.addAll(Extract.facts(s));
            for (String f : out) if (f.matches("\\d.*") && !all.contains(f)) return null;      // a number that wasn't there
            int kept = 0;
            for (String f : in) if (out.contains(f)) kept++;
            if (!in.isEmpty() && kept < in.size() * 0.85) return null;      // information left out
            return clean;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String joined(List<String> ps) {
        StringBuilder sb = new StringBuilder();
        for (String p : ps) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    static String key(String title) {
        String k = title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u0900-\\u0DFF]+", " ").trim();
        return k.length() > 140 ? k.substring(0, 140) : k;
    }

    private static long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static final String CHANNEL = "daily";

    static void makeChannel(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Daily news saved", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("Tells you when today's newspapers has been saved");
        nm.createNotificationChannel(ch);
    }

    private static void notifyDone(Context ctx, int count, List<String> heads) {
        try {
            makeChannel(ctx);
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm == null) return;
            Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String title = count + " new articles saved";
            Notification.InboxStyle style = new Notification.InboxStyle();
            for (String h : heads) style.addLine(h);
            Notification n = new Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(title)
                    .setContentText(heads.isEmpty() ? "Open to read" : heads.get(0))
                    .setStyle(style)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(1, n);
        } catch (RuntimeException ignored) {
            // no permission for notifications: fine, the news is saved anyway
        }
    }
}
