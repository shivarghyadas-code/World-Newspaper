package com.shivarghya.worldnewspaper;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Joins stories of one day that are about the SAME incident but came in with different headlines
 * ("Fire at building housing Bengal poll body chief's office" and "Major fire at Shipping Corporation building in
 * Kolkata"). It compares the headlines, the names and places inside the story text, and the article photos
 * (the same photo, even resized or re-compressed by another site). Different incidents are never joined: the stories
 * must be in the same section, and the text or the photo must clearly point to the same event.
 */
final class Merge {
    private Merge() {
    }

    /** Big places, days and months that many unrelated stories share — they prove nothing. */
    private static final Set<String> COMMON = new HashSet<>(Arrays.asList(
            "india", "indian", "kolkata", "calcutta", "delhi", "mumbai", "bengal", "west", "east", "north", "south",
            "chennai", "bengaluru", "bangalore", "hyderabad", "pune", "china", "us", "usa", "america", "american", "uk",
            "britain", "world", "earth", "january", "february", "march", "april", "may", "june", "july", "august",
            "september", "october", "november", "december", "monday", "tuesday", "wednesday", "thursday", "friday",
            "saturday", "sunday", "pti", "ani", "ians", "reuters", "afp", "said", "according", "officials", "official",
            "minister", "chief", "government", "police", "the", "this", "that", "there", "they", "he", "she", "it",
            "his", "her", "while", "however", "also", "but", "and", "in", "on", "at", "after"));

    private static final int MAX_PHOTO_CHECKS = 16;
    private static final int MAX_STORY = 7000;

    /** Returns how many stories were joined into others. */
    static int sameDay(Context ctx, Db db, String day) {
        Prefs pr = new Prefs(ctx);
        List<Db.News> list = new ArrayList<>();
        for (Db.News n : db.list(null, null, false, 600))
            if (day.equals(n.day) && n.del == 0 && !Topics.RESEARCH.equals(n.topic)) list.add(n);
        Map<String, Pics.Thumb> prints = new HashMap<>();
        int[] budget = {MAX_PHOTO_CHECKS};
        int joined = 0;
        Set<Long> gone = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Db.News a = list.get(i);
            if (gone.contains(a.id)) continue;
            for (int j = i + 1; j < list.size(); j++) {
                Db.News b = list.get(j);
                if (gone.contains(b.id) || !a.topic.equals(b.topic)) continue;
                if (!same(ctx, a, b, prints, budget)) continue;
                Db.News keep = pick(a, b), other = keep == a ? b : a;
                join(ctx, pr, db, keep, other, prints);
                pr.setSmoothed(keep.ukey);
                gone.add(other.id);
                joined++;
                Db.News fresh = db.anyOne(keep.id);
                if (fresh == null) break;
                if (keep == a) {
                    a = fresh;
                    list.set(i, a);
                } else {
                    break;              // a was joined into b
                }
            }
        }
        // stories made from several newspapers before this check: written once as one smooth story
        int redo = 0;
        for (Db.News n : list) {
            if (redo >= 4 || gone.contains(n.id) || !n.source.contains(",") || pr.smoothed(n.ukey)) continue;
            Db.News cur = db.anyOne(n.id);
            if (cur == null || cur.del != 0) continue;
            List<String> lines = cur.pointList();
            List<String> t = Fetcher.smooth(pr, cur.title, lines);
            if (!t.equals(lines)) db.updateStory(cur.id, t, cur.source, cur.checked, cur.grammar, cur.pics, cur.math);
            pr.setSmoothed(n.ukey);
            redo++;
            if (!pr.geminiKey().isEmpty()) {
                try {
                    Thread.sleep(3000);       // stay inside Gemini's free limit
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
        return joined;
    }

    // ------------------------------------------------------------------ is it the same incident?

    static boolean same(Context ctx, Db.News a, Db.News b, Map<String, Pics.Thumb> prints, int[] budget) {
        Set<String> ta = Filter.words(a.title), tb = Filter.words(b.title);
        int titleCommon = 0;
        for (String w : ta) if (tb.contains(w)) titleCommon++;
        if (Filter.sameStory(new Filter.Sig(a.title), new Filter.Sig(b.title))) return true;

        Set<String> na = names(a), nb = names(b);
        int common = 0;
        for (String w : na) if (nb.contains(w)) common++;
        int min = Math.min(na.size(), nb.size());
        if (min == 0) return false;
        double share = (double) common / min;

        // the text alone is clear: the same people, places and organisations, and the headlines tell the same event
        if (titleCommon >= 1 && common >= 4 && share >= 0.3) return true;
        if (common >= 6 && share >= 0.45) return true;

        // the text is close but not clear: the same photo settles it
        if ((titleCommon >= 1 && common >= 2) || common >= 3) return samePhoto(ctx, a, b, prints, budget);
        return false;
    }

    /** Names, places and organisations in the story text (capitalised words that don't start a sentence, and short
     *  capital-letter names like SCI or ISRO). */
    static Set<String> names(Db.News n) {
        Set<String> out = new HashSet<>();
        List<String> parts = new ArrayList<>(n.pointList());

        for (String p : parts)
            for (String s : Extract.sentences(p)) {
                String[] toks = s.split("[^A-Za-z0-9'\u2019]+");
                boolean first = true;
                for (String t : toks) {
                    if (t.isEmpty()) continue;
                    t = t.replaceAll("['\u2019]s?$", "");
                    boolean acronym = t.length() >= 2 && t.length() <= 6 && t.equals(t.toUpperCase(Locale.ROOT))
                            && t.matches(".*[A-Z].*");
                    if (first) {
                        first = false;
                        if (!acronym) continue;
                    }
                    if (!acronym && (t.length() < 3 || !Character.isUpperCase(t.charAt(0)))) continue;
                    String w = t.toLowerCase(Locale.ROOT);
                    if (COMMON.contains(w) || Filter.plain(w)) continue;
                    out.add(w);
                }
            }
        return out;
    }

    private static boolean samePhoto(Context ctx, Db.News a, Db.News b, Map<String, Pics.Thumb> prints, int[] budget) {
        List<String[]> pa = Media.split(a.pics), pb = Media.split(b.pics);
        if (pa.isEmpty() || pb.isEmpty()) return false;
        Set<String> keys = new HashSet<>();
        for (String[] x : pa) keys.add(Media.picKey(x[0]));
        for (String[] x : pb) if (keys.contains(Media.picKey(x[0]))) return true;      // the very same picture file
        List<Pics.Thumb> fa = prints(ctx, pa, prints, budget), fb = prints(ctx, pb, prints, budget);
        for (Pics.Thumb x : fa) for (Pics.Thumb y : fb) if (Pics.samePicture(x, y)) return true;
        return false;
    }

    private static List<Pics.Thumb> prints(Context ctx, List<String[]> pics, Map<String, Pics.Thumb> cache, int[] budget) {
        List<Pics.Thumb> out = new ArrayList<>();
        for (int i = 0; i < pics.size() && i < Media.MAX_PICS; i++) {
            String u = pics.get(i)[0];
            if (cache.containsKey(u)) {
                Pics.Thumb v = cache.get(u);
                if (v != null) out.add(v);
                continue;
            }
            if (budget[0] <= 0) continue;
            budget[0]--;
            Pics.Thumb v = Pics.fingerprint(ctx, u);
            cache.put(u, v);
            if (v != null) out.add(v);
        }
        return out;
    }

    // ------------------------------------------------------------------ joining

    /** The story that stays: the fuller one (the same choice on both devices). */
    private static Db.News pick(Db.News a, Db.News b) {
        int la = a.pointList().size(), lb = b.pointList().size();
        if (la != lb) return la > lb ? a : b;
        return a.ukey.compareTo(b.ukey) <= 0 ? a : b;
    }

    private static void join(Context ctx, Prefs pr, Db db, Db.News keep, Db.News other, Map<String, Pics.Thumb> prints) {
        List<String> lines = new ArrayList<>(keep.pointList());
        List<String> extra = Extract.story(keep.title, other.pointList(), null, MAX_STORY, lines);
        lines.addAll(extra);
        lines = Fetcher.smooth(pr, keep.title, lines);      // one smooth story: each fact once

        String source = keep.source;
        for (String s : other.source.split(",\\s*"))
            if (!s.trim().isEmpty() && !source.toLowerCase(Locale.ROOT).contains(s.trim().toLowerCase(Locale.ROOT)))
                source = source.isEmpty() ? s.trim() : source + ", " + s.trim();

        List<String[]> pics = Media.split(keep.pics);
        Set<String> pk = new HashSet<>();
        for (String[] x : pics) pk.add(Media.picKey(x[0]));
        int[] plenty = {12};
        List<Pics.Thumb> have = prints(ctx, pics, prints, plenty);
        for (String[] x : Media.split(other.pics)) {
            if (pics.size() >= Media.MAX_PICS || !pk.add(Media.picKey(x[0]))) continue;
            // the same photo from another newspaper (another address, another size) is shown once
            List<String[]> one = new ArrayList<>();
            one.add(x);
            List<Pics.Thumb> fx = prints(ctx, one, prints, plenty);
            boolean dup = false;
            for (Pics.Thumb f : fx) for (Pics.Thumb h : have) if (Pics.samePicture(f, h)) dup = true;
            if (dup) continue;
            pics.add(x);
            have.addAll(fx);
        }
        List<String[]> math = Media.split(keep.math);
        Set<String> mk = new HashSet<>();
        for (String[] x : math) mk.add(x[0]);
        for (String[] x : Media.split(other.math)) if (math.size() < Media.MAX_MATH && mk.add(x[0])) math.add(x);

        String picsOut = pics.isEmpty() ? (keep.pics.isEmpty() && other.pics.isEmpty() ? "" : Media.NONE) : Media.join(pics);
        String mathOut = math.isEmpty() ? (keep.math.isEmpty() && other.math.isEmpty() ? "" : Media.NONE) : Media.join(math);
        db.updateStory(keep.id, lines, source, keep.checked, keep.grammar, picsOut, mathOut);
        if (other.star && !keep.star) db.setStar(keep.id, true);
        db.moveWords(other.id, keep.id, keep.ukey);
        db.deleteForever(other.id);           // not to the bin: it lives on inside the joined story
    }
}
