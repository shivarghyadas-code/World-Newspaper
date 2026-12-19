package com.shivarghya.worldnewspaper;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads RSS 2.0 and Atom feeds. Written with simple patterns instead of a strict XML parser,
 * because many news feeds have small XML mistakes that make strict parsers give up.
 */
final class Rss {
    private Rss() {}

    static final class Entry {
        String title = "";
        String link = "";
        String desc = "";       // HTML
        String content = "";    // full HTML body, when the feed carries it (NASA does)
        String source = "";     // publisher name (Google News puts it in <source>)
        long time;              // 0 = unknown
    }

    private static final Pattern ITEM = Pattern.compile("<item\\b[^>]*>(.*?)</item>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTRY = Pattern.compile("<entry\\b[^>]*>(.*?)</entry>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ATOM_LINK = Pattern.compile("<link\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HREF = Pattern.compile("href\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern REL = Pattern.compile("rel\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    static List<Entry> parse(String xml) {
        List<Entry> out = new ArrayList<>();
        if (xml == null) return out;
        Matcher m = ITEM.matcher(xml);
        boolean atom = false;
        if (!m.find()) {
            m = ENTRY.matcher(xml);
            atom = true;
            if (!m.find()) return out;
        }
        do {
            String b = m.group(1);
            Entry e = new Entry();
            e.title = cleanTitle(tag(b, "title"));
            if (atom) {
                Matcher lm = ATOM_LINK.matcher(b);
                while (lm.find()) {
                    String attrs = lm.group(1);
                    Matcher h = HREF.matcher(attrs);
                    if (!h.find()) continue;
                    Matcher r = REL.matcher(attrs);
                    String rel = r.find() ? r.group(1) : "alternate";
                    if (rel.equals("alternate") || e.link.isEmpty()) e.link = Html.decode(h.group(1)).trim();
                }
                e.desc = body(tag(b, "summary"));
                e.content = body(tag(b, "content"));
            } else {
                e.link = Html.decode(Html.uncdata(tag(b, "link"))).trim();
                if (e.link.isEmpty()) {
                    String g = Html.decode(Html.uncdata(tag(b, "guid"))).trim();
                    if (g.startsWith("http")) e.link = g;
                }
                e.desc = body(tag(b, "description"));
                e.content = body(tag(b, "content:encoded"));
            }
            e.source = Html.text(Html.uncdata(tag(b, "source")));
            String date = tag(b, "pubDate");
            if (date.isEmpty()) date = tag(b, "published");
            if (date.isEmpty()) date = tag(b, "updated");
            if (date.isEmpty()) date = tag(b, "dc:date");
            e.time = parseDate(Html.uncdata(date).trim());
            if (!e.title.isEmpty() && e.link.startsWith("http")) out.add(e);
        } while (m.find());
        return out;
    }

    /** Inside of the first <name ...>...</name>, raw. */
    static String tag(String block, String name) {
        Pattern p = Pattern.compile("<" + Pattern.quote(name) + "(\\s[^>]*)?>(.*?)</" + Pattern.quote(name) + ">",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(block);
        return m.find() ? m.group(2) : "";
    }

    /** Feed text that holds HTML: either CDATA (raw HTML) or escaped HTML. */
    private static String body(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String t = raw.trim();
        if (t.startsWith("<![CDATA[")) return Html.uncdata(t);
        return Html.decode(t);
    }

    private static String cleanTitle(String raw) {
        String t = Html.uncdata(raw);
        t = Html.decode(t);      // escaped once in the XML
        t = Html.text(t);        // strip tags and decode a second layer if there was one
        return t;
    }

    private static final String[] FORMATS = {
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, d MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm Z",
            "dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
    };

    static long parseDate(String s) {
        if (s == null || s.isEmpty()) return 0;
        s = s.replaceAll("\\s+", " ").trim();
        for (String f : FORMATS) {
            try {
                SimpleDateFormat df = new SimpleDateFormat(f, Locale.US);
                if (f.endsWith("'Z'") || !f.contains("Z") && !f.contains("X") && !f.contains("z")) {
                    df.setTimeZone(TimeZone.getTimeZone("UTC"));
                }
                df.setLenient(false);
                ParsePosition pp = new ParsePosition(0);
                Date d = df.parse(s, pp);
                if (d != null && pp.getIndex() >= Math.min(s.length(), 16)) return d.getTime();
            } catch (RuntimeException ignored) {
                // try the next format
            }
        }
        return 0;
    }
}
