package com.shivarghya.worldnewspaper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pulls the useful part out of a news page: the article's own paragraphs, then only the sentences
 * that carry the facts of the story (what, where, when, numbers), without politics, ads or "also read".
 */
final class Extract {
    private Extract() {}

    private static final int F = Pattern.DOTALL | Pattern.CASE_INSENSITIVE;
    private static final Pattern DROP_BLOCKS = Pattern.compile(
            "<(script|style|noscript|svg|header|footer|nav|aside|form|figure|figcaption|button|select|iframe|template)\\b.*?</\\1\\s*>", F);
    private static final Pattern COMMENTS = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern ARTICLE = Pattern.compile("<article\\b.*</article>", F);
    private static final Pattern PARA = Pattern.compile("<p\\b[^>]*>(.*?)</p\\s*>", F);
    private static final Pattern LD_BODY = Pattern.compile("\"articleBody\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.){200,})\"", Pattern.DOTALL);
    private static final Pattern META_DESC = Pattern.compile(
            "<meta\\b[^>]*(?:property|name)\\s*=\\s*[\"'](?:og:description|description|twitter:description)[\"'][^>]*>", F);
    private static final Pattern CONTENT_ATTR = Pattern.compile("content\\s*=\\s*\"([^\"]*)\"|content\\s*=\\s*'([^']*)'", F);

    /** Words that mark page furniture, not news. */
    static final Pattern JUNK = Pattern.compile("(?i)(also read|read also|read more|read here|click here|tap here|subscribe|newsletter|sign up|sign in|log ?in|follow us|follow the|download the|our app|whatsapp|telegram|advertisement|sponsored|disclaimer|copyright|all rights reserved|cookies?|privacy policy|terms of (?:use|service)|with inputs from|this story has been|this article (?:was|has|is)|first published|updated on|published on|last updated|image credit|photo credit|credits?:|getty images|\\(photo|file photo|pti photo|watch:|listen to|share this|comments?\\b|t&c|catch all the|get the latest|breaking news,|for more news|top headlines|also watch|recommended for you|you may also like|trending|\\bad\\b|loading\\.\\.\\.|javascript|browser|reprints?|e-?paper|(?:edited|written) by)");

    /** Paragraphs of the article, cleaned. */
    static List<String> paragraphs(String html) {
        if (html == null || html.isEmpty()) return new ArrayList<>();

        // A) the hidden copy some sites keep in their JSON-LD "articleBody"
        List<String> ld = new ArrayList<>();
        Matcher m = LD_BODY.matcher(html);
        String best = "";
        while (m.find()) {
            String b = m.group(1);
            if (b.length() > best.length()) best = b;
        }
        if (best.length() > 400) {
            String body = Html.text(Html.decode(Html.unescapeJson(best)));
            for (String p : body.split("(?<=[.!?\u201D\"])\\s{2,}|\\s*\u2022\\s*")) {
                p = repair(Html.clean(p));
                if (good(p)) ld.add(p);
            }
        }

        // B) the visible paragraphs, preferring those inside <article>
        List<String> vis = new ArrayList<>();
        String h = COMMENTS.matcher(html).replaceAll(" ");
        h = DROP_BLOCKS.matcher(h).replaceAll(" ");
        Matcher am = ARTICLE.matcher(h);
        String scope = h;
        if (am.find()) {
            String inner = am.group();
            if (Html.text(inner).length() > 800) scope = inner;
        }
        Matcher pm = PARA.matcher(scope);
        while (pm.find()) {
            String p = repair(Html.text(pm.group(1)));
            if (good(p) && !vis.contains(p)) vis.add(p);
        }

        // The visible text is what readers see, so it wins unless it is clearly missing parts.
        // (Some sites' hidden copy runs words together or drops apostrophes: "KumariNew Delhi", "India s".)
        int lv = joinedLength(vis), ll = joinedLength(ld);
        if (lv > 300 && lv >= ll * 0.6) return vis;
        if (ll > 400) return ld;
        if (lv > 300) return vis;

        // C) last resort: the page's own short description (only if it says more than the few paragraphs found)
        List<String> out = new ArrayList<>();
        Matcher mm = META_DESC.matcher(html);
        while (mm.find()) {
            Matcher c = CONTENT_ATTR.matcher(mm.group());
            if (c.find()) {
                String d = repair(Html.text(Html.decode(c.group(1) != null ? c.group(1) : c.group(2))));
                if (d.length() > 60 && !out.contains(d)) {
                    out.add(d);
                    break;
                }
            }
        }
        return joinedLength(out) > joinedLength(vis) ? out : vis;
    }

    // ------------------------------------------------------------------ repairs of badly joined text

    private static final java.util.regex.Pattern NO_SPACE_AFTER_STOP =
            java.util.regex.Pattern.compile("(?<=[a-z0-9%)\\]\"\u201D\u2019])([.!?])(?=[A-Z][a-z])");
    private static final java.util.regex.Pattern NO_SPACE_AFTER_COMMA = java.util.regex.Pattern.compile("(?<=[a-z]),(?=[A-Za-z])");
    private static final java.util.regex.Pattern LOST_APOS_S =
            java.util.regex.Pattern.compile("(?<=\\b[A-Za-z]{2,40}) s(?=\\s+[a-z])");
    private static final java.util.regex.Pattern LOST_APOS_T =
            java.util.regex.Pattern.compile("(?i)\\b(don|doesn|didn|isn|wasn|aren|weren|can|couldn|shouldn|wouldn|won|haven|hasn|hadn) t\\b");
    private static final java.util.regex.Pattern BYLINE = java.util.regex.Pattern.compile(
            "^(?:By|BY|Written by)\\s+(?:(?!(?:The|A|An|In|On|At|As|This|That|It|For|With|After|Amid|Scientists|Researchers)\\b)"
            + "[A-Z][A-Za-z.'\u2019-]*\\s*){1,4}(?:[|,:\\-\u2013\u2014]\\s*)?");
    private static final java.util.regex.Pattern CITY_DATELINE =
            java.util.regex.Pattern.compile("^(?:[A-Z][a-z]+(?:\\s[A-Z][a-z]+)?)\\s?(?:\\([A-Za-z]{2,8}\\))?\\s?:\\s+(?=[A-Z])");

    /**
     * Fixes text that a site stored badly: a missing space after a full stop ("(IMD).The" -> "(IMD). The"),
     * an apostrophe turned into a space ("India s cyclone" -> "India's cyclone", "don t" -> "don't"),
     * and a writer's name or place name stuck to the start ("By Ankita KumariNew Delhi: The..." -> "The...").
     */
    static String repair(String s) {
        if (s == null || s.isEmpty()) return s == null ? "" : s;
        String t = s;
        t = NO_SPACE_AFTER_STOP.matcher(t).replaceAll("$1 ");
        t = NO_SPACE_AFTER_COMMA.matcher(t).replaceAll(", ");
        t = LOST_APOS_S.matcher(t).replaceAll("\u2019s");
        t = LOST_APOS_T.matcher(t).replaceAll("$1\u2019t");
        java.util.regex.Matcher b = BYLINE.matcher(t);
        if (b.find() && t.length() - b.end() > 40) t = t.substring(b.end());
        java.util.regex.Matcher d = CITY_DATELINE.matcher(t);
        if (d.find() && d.end() < 40 && t.length() - d.end() > 40) t = t.substring(d.end());
        return t;
    }

    private static int joinedLength(List<String> ps) {
        int n = 0;
        for (String p : ps) n += p.length();
        return n;
    }

    private static boolean good(String p) {
        if (p.length() < 60) return false;
        if (p.split(" ").length < 9) return false;
        if (p.length() < 200 && JUNK.matcher(p).find()) return false;
        int letters = 0;
        for (int i = 0; i < p.length(); i++) if (Character.isLetter(p.charAt(i))) letters++;
        return letters > p.length() * 0.6;
    }

    // ------------------------------------------------------------------ sentences

    private static final String[] ABBR = {"mr", "mrs", "ms", "dr", "prof", "st", "no", "vs", "lt", "col", "gen", "sr",
            "jr", "inc", "ltd", "co", "corp", "govt", "dept", "approx", "est", "fig", "al", "e.g", "i.e", "u.s", "u.k",
            "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec", "km", "sq", "ft",
            "rs", "smt", "sh", "capt", "maj", "brig", "mt", "ph.d"};

    /** Splits text into sentences without breaking at "Dr." or "3.5". */
    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        int start = 0;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c != '.' && c != '!' && c != '?') continue;
            int j = i + 1;
            while (j < n && (text.charAt(j) == '"' || text.charAt(j) == '\u201D' || text.charAt(j) == '\'' || text.charAt(j) == '\u2019' || text.charAt(j) == ')')) j++;
            if (j < n && text.charAt(j) != ' ') continue;          // 3.5, U.S.A., etc.
            int k = j;
            while (k < n && text.charAt(k) == ' ') k++;
            if (k < n) {
                char next = text.charAt(k);
                if (!(Character.isUpperCase(next) || Character.isDigit(next) || next == '"' || next == '\u201C' || next == '(' || next == '\'' || next == '\u2018')) continue;
            }
            if (c == '.') {
                int w = i - 1;
                while (w >= start && (Character.isLetter(text.charAt(w)) || text.charAt(w) == '.')) w--;
                String word = text.substring(w + 1, i).toLowerCase(Locale.ROOT);
                if (word.length() == 1) continue;                  // initials like "A. P. J."
                boolean abbr = false;
                for (String a : ABBR) if (a.equals(word)) { abbr = true; break; }
                if (abbr) continue;
            }
            String s = text.substring(start, j).trim();
            if (!s.isEmpty()) out.add(s);
            start = k;
            i = k - 1;
        }
        if (start < n) {
            String s = text.substring(start).trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static final Pattern NUMBER = Pattern.compile("\\d");
    /** Sentences that explain why or how carry the knowledge, so they get a bonus. */
    private static final Pattern CAUSE = Pattern.compile("(?i)\\b(due to|because|caused by|cause of|as a result|led to|leads to|resulted in|which means|this means|allows?|enables?|helps? (?:scientists|researchers)|first time|first-ever|for the first time|record|largest|smallest|oldest|deepest|fastest|discovered|found that|showed that|shows that|reveals?|revealed|made of|consists? of|works by|uses? a)\\b");
    private static final Pattern DATELINE_CAPS = Pattern.compile("^[A-Z][A-Z .]{2,25}(?:,\\s*[A-Z][a-z]{2,8}\\.?\\s*\\d{1,2})?\\s*(?:\\([A-Za-z]{2,8}\\))?\\s*[:\\-\u2013\u2014]\\s+");
    private static final Pattern DATELINE_AGENCY = Pattern.compile("^[A-Z][a-z]+(?:\\s[A-Z][a-z]+)?(?:,\\s*[A-Z][a-z]{2,8}\\.?\\s*\\d{1,2})?\\s*\\((?:PTI|IANS|ANI|Reuters|AP|AFP|UNI)\\)\\s*[:\\-\u2013\u2014]?\\s*");

    /**
     * The saved part: up to {@code max} sentences. The lead sentence (it usually says what happened)
     * always comes first; the rest are picked by how much they share with the headline and topic,
     * and by having numbers (dates, toll, distances, money). Kept in the article's own order.
     */
    static List<String> keyPoints(String title, String topic, List<String> paras, Filter filter, int max) {
        paras = body(paras);
        Set<String> tw = Filter.words(title);
        List<String> all = new ArrayList<>();
        int paraIndex = 0;
        List<Integer> paraOf = new ArrayList<>();
        for (String p : paras) {
            for (String s : sentences(p)) {
                all.add(s);
                paraOf.add(paraIndex);
            }
            paraIndex++;
            if (all.size() > 160) break;
        }

        Pattern topicKw = topicPattern(topic);
        List<double[]> scored = new ArrayList<>();      // {index, score}
        int lead = -1;
        for (int i = 0; i < all.size(); i++) {
            String s = tidy(all.get(i));
            all.set(i, s);
            if (s.length() < 40 || s.length() > 420) continue;
            if (JUNK.matcher(s).find()) continue;
            if (filter != null && !filter.sentenceOk(s)) continue;
            if (s.endsWith("?") || s.endsWith(":")) continue;
            Set<String> sw = Filter.words(s);
            if (sw.size() < 5) continue;
            int overlap = 0;
            for (String w : tw) if (sw.contains(w)) overlap++;
            // a sentence that only repeats the headline adds nothing
            if (sw.size() <= tw.size() + 2 && overlap >= Math.max(3, tw.size() - 1)) continue;
            double score = overlap * 2.0;
            if (NUMBER.matcher(s).find()) score += 1.0;
            if (CAUSE.matcher(s).find()) score += 1.2;
            if (topicKw != null) score += Math.min(3, Topics.hits(topicKw, s)) * 0.8;
            int pi = paraOf.get(i);
            if (pi == 0) score += 2.0; else if (pi <= 2) score += 1.0; else if (pi <= 5) score += 0.4;
            if (s.startsWith("\"") || s.startsWith("\u201C")) score -= 1.0;     // quotes are opinions more often than facts
            if (lead < 0 && overlap >= 1) lead = i;
            scored.add(new double[]{i, score});
        }

        List<Integer> chosen = new ArrayList<>();
        int chars = 0;
        if (lead >= 0) {
            chosen.add(lead);
            chars += all.get(lead).length();
        }
        Collections.sort(scored, (a, b) -> Double.compare(b[1], a[1]));
        for (double[] sc : scored) {
            if (chosen.size() >= max || chars > 1900) break;
            int i = (int) sc[0];
            if (chosen.contains(i)) continue;
            if (sc[1] < 1.0) continue;
            boolean dup = false;
            Set<String> sw = Filter.words(all.get(i));
            for (int c : chosen) if (Filter.similar(sw, Filter.words(all.get(c)))) { dup = true; break; }
            if (dup) continue;
            chosen.add(i);
            chars += all.get(i).length();
        }
        Collections.sort(chosen);
        List<String> out = new ArrayList<>();
        for (int i : chosen) out.add(all.get(i));
        return out;
    }

    /**
     * The whole story: every factual sentence of the article, in the article's own order, so the full incident is
     * covered (what happened, how and why, the toll, rescue, background, what comes next). Dropped: page furniture,
     * politics and blame, questions, lines that only repeat the headline, and lines that repeat {@code already}
     * (used to add only the NEW facts from a second newspaper's report of the same story).
     */
    static List<String> story(String title, List<String> paras, Filter filter, int maxChars, List<String> already) {
        paras = body(paras);
        Set<String> tw = Filter.words(title);
        List<Set<String>> have = new ArrayList<>();
        Set<String> covered = new java.util.HashSet<>();     // every word the story already has
        int chars = 0;
        if (already != null) for (String a : already) {
            Set<String> aw = Filter.words(a);
            have.add(aw);
            covered.addAll(aw);
            chars += a.length();
        }
        boolean merging = already != null && !already.isEmpty();
        List<String> out = new ArrayList<>();
        int seen = 0;
        for (String p : paras) {
            for (String raw : sentences(p)) {
                if (++seen > 220) return out;
                String s = tidy(raw);
                if (s.length() < 30 || s.length() > 600) continue;
                if (JUNK.matcher(s).find()) continue;
                if (filter != null && !filter.sentenceOk(s)) continue;
                if (s.endsWith("?") || s.endsWith(":")) continue;
                Set<String> sw = Filter.words(s);
                if (sw.size() < 4) continue;
                int overlap = 0;
                for (String w : tw) if (sw.contains(w)) overlap++;
                if (sw.size() <= tw.size() + 2 && overlap >= Math.max(3, tw.size() - 1)) continue;
                boolean dup = false;
                for (Set<String> h : have) if (Filter.similar(sw, h)) { dup = true; break; }
                if (dup) continue;
                if (merging && sw.size() >= 5) {
                    // a second report: skip lines whose facts the story already has
                    int known = 0;
                    for (String w : sw) if (covered.contains(w)) known++;
                    if (known >= sw.size() * 0.75) continue;
                }
                if (chars + s.length() > maxChars) return out;
                out.add(s);
                have.add(sw);
                if (merging) covered.addAll(sw);
                chars += s.length();
            }
        }
        return out;
    }

    private static final Pattern VIDEO_NOTE = Pattern.compile("(?i)\\(?\\s*(?:the )?(?:full |watch (?:the )?(?:full )?)?video (?:is )?(?:available|here)\\b[^)]*\\)?");
    private static final Pattern URL = Pattern.compile("(?i)(?:\\bhttps?://|\\bwww\\.|\\bpic\\.twitter\\.com/|\\bt\\.co/|\\bbit\\.ly/)\\S*");
    private static final Pattern TAGS = Pattern.compile("(?<![\\w&])[#@][A-Za-z_][\\w]*");
    private static final Pattern DESK = Pattern.compile("(?i)(desk brings together|operating round the clock|experienced editors,? reporters|our (?:news )?desk|news desk\\b|team of (?:journalists|editors|reporters)|for (?:the )?latest (?:news|updates)|stay updated|visit (?:our|the) website)");

    /** The newspaper's own footer: who owns it, its trustees, sister papers, credits. Nothing after it is the story. */
    static final Pattern FOOTER = Pattern.compile("(?i)(is (?:a )?free,? objective|sister publications?|all rights reserved|\\(c\\) ?\\d{4}|\u00A9|"
            + "^\\(?press trust of india\\)?\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? \\d|"
            + "^(?:related|more|top|latest|trending) (?:news|stories|articles|from)\\b)");

    /** Lines about the newspaper itself, not the news (dropped one by one; the article goes on after them). */
    static final Pattern PAPER = Pattern.compile("(?i)(board of trustees|\\bthe tribune trust\\b|"
            + "is (?:an? |the )?(?:leading|premier|independent) (?:news|media|daily|newspaper))");

    /** The article's own paragraphs: stops at the footer, and leaves out lines that are just links to other news
     *  (headlines without a full stop). */
    static List<String> body(List<String> paras) {
        List<String> out = new ArrayList<>();
        for (String p : paras) {
            String t = p.trim();
            if (FOOTER.matcher(t).find()) break;
            if (t.length() < 220 && !t.matches("(?s).*[.!?\"'\u201D\u2019)]$")) continue;     // a headline / link
            out.add(p);
        }
        return out.isEmpty() ? paras : out;
    }

    /** A line that is the headline of some other news ("X Firing: gang claims ...") and not about this story. */
    static boolean otherHeadline(String line, Set<String> storyWords) {
        int c = line.indexOf(": ");
        if (c < 8 || c > 110) return false;
        String head = line.substring(0, c);
        String[] ws = head.split("\\s+");
        int caps = 0, n = 0;
        for (String w : ws) {
            if (w.isEmpty() || !Character.isLetter(w.charAt(0))) continue;
            n++;
            if (Character.isUpperCase(w.charAt(0))) caps++;
        }
        boolean titleCase = n >= 2 && caps >= n * 0.6;
        int shared = 0;
        for (String w : Filter.words(line)) if (!Filter.plain(w) && storyWords.contains(w)) shared++;
        return titleCase ? shared < 2 : shared == 0;
    }

    /** A saved story's lines, cleaned: no links, no footer, no other news's headlines. */
    static List<String> cleanStory(String title, List<String> lines) {
        Set<String> story = new java.util.HashSet<>(Filter.words(title));
        for (int i = 0; i < lines.size() && i < 3; i++) story.addAll(Filter.words(lines.get(i)));
        List<String> out = new ArrayList<>();
        for (String l : lines) {
            String c = clean(l);
            if (c.isEmpty() || otherHeadline(c, story)) continue;
            out.add(c);
        }
        return out;
    }

    /** Takes links, hashtags, @handles and "(Full video available on ...)" out of a line; "" when nothing real is left. */
    static String clean(String s) {
        if (s == null) return "";
        if (DESK.matcher(s).find() || FOOTER.matcher(s.trim()).find() || PAPER.matcher(s).find()) return "";
        if (s.split(";", -1).length > 3) return "";          // a list of names (trustees, a board), not a fact
        String t = VIDEO_NOTE.matcher(s).replaceAll(" ");
        t = URL.matcher(t).replaceAll(" ");
        t = TAGS.matcher(t).replaceAll(" ");
        t = t.replaceAll("\\(\\s*[-\u2013\u2014:|,]*\\s*\\)", " ")
                .replaceAll("\\s+([.,;:!?])", "$1")
                .replaceAll("\\s{2,}", " ")
                .replaceAll("[\\s\\-\u2013\u2014:|(]+$", "")
                .trim();
        if (t.length() < 8 || t.split(" ").length < 3) return "";
        if (!t.matches(".*[.!?\"'\u201D\u2019)]$")) t = t + ".";
        return t;
    }

    private static final Pattern FACT = Pattern.compile("\\b\\d[\\d.,:]*\\b|(?<=\\S\\s)[A-Z][A-Za-z]{2,}|\\b[A-Z]{2,6}\\b");

    /** The hard facts of a line: its numbers and names. */
    static Set<String> facts(String s) {
        Set<String> out = new java.util.HashSet<>();
        Matcher m = FACT.matcher(s);
        while (m.find()) {
            String f = m.group().toLowerCase(Locale.ROOT).replaceAll("[.,:]+$", "");
            if (!f.isEmpty() && !Filter.plain(f)) out.add(f);
        }
        return out;
    }

    /**
     * A story joined from several reports: each fact once. A line goes when an earlier line already says the same
     * thing (most of its words, and none of its numbers or names is new), and a line that has nothing to do with the
     * story (a "related news" headline the page carried) goes too.
     */
    static List<String> tighten(String title, List<String> lines) {
        List<Set<String>> words = new ArrayList<>();
        for (String l : lines) words.add(Filter.words(l));
        Set<String> tw = Filter.words(title);
        List<String> out = new ArrayList<>();
        List<Set<String>> keptWords = new ArrayList<>();
        Set<String> keptFacts = new java.util.HashSet<>(facts(title));
        Set<String> keptAll = new java.util.HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            Set<String> w = words.get(i);
            if (w.isEmpty()) continue;
            // off the story: not one word shared with the headline or any other line
            if (w.size() >= 5) {
                boolean shares = false;
                for (String x : w) if (tw.contains(x)) { shares = true; break; }
                for (int j = 0; j < lines.size() && !shares; j++) {
                    if (j == i) continue;
                    for (String x : w) if (!Filter.plain(x) && words.get(j).contains(x)) { shares = true; break; }
                }
                if (!shares) continue;
            }
            Set<String> f = facts(l);
            boolean newFact = false;
            for (String x : f) if (!keptFacts.contains(x)) { newFact = true; break; }
            boolean repeat = false;
            if (!newFact) {
                for (Set<String> k : keptWords) {
                    int c = 0;
                    for (String x : w) if (k.contains(x)) c++;
                    if (c >= w.size() * 0.6) { repeat = true; break; }
                }
                if (!repeat && w.size() >= 4) {
                    int c = 0;
                    for (String x : w) if (keptAll.contains(x)) c++;
                    if (c >= w.size() * 0.65) repeat = true;
                }
            }
            if (repeat) continue;
            out.add(l);
            keptWords.add(w);
            keptAll.addAll(w);
            keptFacts.addAll(f);
        }
        return out.isEmpty() ? lines : out;
    }

    /** Removes "NEW DELHI (PTI):" style datelines from the start of a sentence. */
    static String tidy(String s) {
        String t = clean(s);
        for (Pattern p : new Pattern[]{DATELINE_AGENCY, DATELINE_CAPS}) {
            Matcher m = p.matcher(t);
            if (m.find() && m.end() < 60 && m.end() < t.length() - 30) t = t.substring(m.end()).trim();
        }
        t = t.replaceAll("^[\u2022\\-\u2013\u2014*\\s]+", "");
        if (!t.isEmpty() && Character.isLowerCase(t.charAt(0))) t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        return t;
    }

    static Pattern topicPattern(String topic) {
        switch (topic) {
            case Topics.SPACE: return Topics.KW_SPACE;
            case Topics.NATURE: return Topics.KW_NATURE;
            case Topics.TECH: return Topics.KW_TECH;
            case Topics.HEALTH: return Topics.KW_HEALTH;
            case Topics.INCIDENT: return Topics.KW_INCIDENT;
            case Topics.SCIENCE: return Topics.KW_SCIENCE;
            default: return null;
        }
    }
}
