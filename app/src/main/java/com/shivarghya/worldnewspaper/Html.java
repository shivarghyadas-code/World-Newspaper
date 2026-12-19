package com.shivarghya.worldnewspaper;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small HTML/XML text helpers (plain Java, no Android parts, so they can be tested anywhere). */
final class Html {
    private Html() {}

    private static final Map<String, String> NAMED = new HashMap<>();
    static {
        String[][] e = {
                {"amp", "&"}, {"lt", "<"}, {"gt", ">"}, {"quot", "\""}, {"apos", "'"}, {"nbsp", " "},
                {"rsquo", "’"}, {"lsquo", "‘"}, {"rdquo", "”"}, {"ldquo", "“"},
                {"ndash", "–"}, {"mdash", "—"}, {"hellip", "…"}, {"deg", "°"},
                {"bull", "•"}, {"middot", "·"}, {"times", "×"}, {"copy", "©"},
                {"reg", "®"}, {"trade", "™"}, {"euro", "€"}, {"pound", "£"},
                {"rupee", "₹"}, {"plusmn", "±"}, {"micro", "µ"}, {"sup2", "²"},
                {"sup3", "³"}, {"frac12", "½"}, {"frac14", "¼"}, {"eacute", "é"},
                {"aacute", "á"}, {"uuml", "ü"}, {"ouml", "ö"}, {"auml", "ä"},
                {"shy", ""}, {"zwj", ""}, {"zwnj", ""}, {"thinsp", " "}, {"ensp", " "}, {"emsp", " "},
                {"laquo", "«"}, {"raquo", "»"}, {"prime", "′"}, {"Prime", "″"},
                {"alpha", "α"}, {"beta", "β"}, {"gamma", "γ"}, {"mu", "μ"},
                {"pi", "π"}, {"lambda", "λ"}, {"Omega", "Ω"}, {"minus", "−"},
        };
        for (String[] p : e) NAMED.put(p[0], p[1]);
    }

    private static final Pattern ENTITY = Pattern.compile("&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z][a-zA-Z0-9]{1,8});");

    /** Turns &amp;amp; &#8217; &rsquo; ... into real characters. Unknown names are left as they are. */
    static String decode(String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        Matcher m = ENTITY.matcher(s);
        StringBuffer sb = new StringBuffer(s.length());
        while (m.find()) {
            String g = m.group(1);
            String rep = null;
            try {
                if (g.startsWith("#x") || g.startsWith("#X")) {
                    rep = new String(Character.toChars(Integer.parseInt(g.substring(2), 16)));
                } else if (g.startsWith("#")) {
                    rep = new String(Character.toChars(Integer.parseInt(g.substring(1))));
                } else {
                    rep = NAMED.get(g);
                }
            } catch (RuntimeException ignored) {
                rep = null;
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(rep != null ? rep : m.group()));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)\\]\\]>", Pattern.DOTALL);

    /** Removes CDATA wrappers, keeping what is inside. */
    static String uncdata(String s) {
        if (s == null) return "";
        if (!s.contains("<![CDATA[")) return s;
        return CDATA.matcher(s).replaceAll("$1");
    }

    private static final Pattern BREAKS = Pattern.compile("(?i)<\\s*(br|/p|/div|/li|/h[1-6])\\b[^>]*>");
    private static final Pattern TAGS = Pattern.compile("<[^>]*>");
    private static final Pattern SPACES = Pattern.compile("[ \\t\\x0B\\f\\r\\u00A0\\u2009\\u200A\\u202F]+");

    /** HTML fragment to plain text on one line. */
    static String text(String html) {
        if (html == null) return "";
        String s = BREAKS.matcher(html).replaceAll(" ");
        s = TAGS.matcher(s).replaceAll(" ");
        s = decode(s);
        s = s.replace('\n', ' ');
        return SPACES.matcher(s).replaceAll(" ").trim();
    }

    /** Collapses whitespace. */
    static String clean(String s) {
        if (s == null) return "";
        return SPACES.matcher(s.replace('\n', ' ')).replaceAll(" ").trim();
    }

    private static final Pattern U_ESC = Pattern.compile("\\\\+u([0-9a-fA-F]{4})");

    /** Undoes JSON-style escapes, even when they were escaped twice (\\u003d). */
    static String unescapeJson(String s) {
        if (s == null) return "";
        Matcher m = U_ESC.matcher(s);
        StringBuffer sb = new StringBuffer(s.length());
        while (m.find()) {
            char c = (char) Integer.parseInt(m.group(1), 16);
            m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf(c)));
        }
        m.appendTail(sb);
        String r = sb.toString();
        r = r.replace("\\\\/", "/").replace("\\/", "/");
        r = r.replace("\\\\\"", "\"").replace("\\\"", "\"");
        r = r.replace("\\n", " ").replace("\\r", " ").replace("\\t", " ");
        r = r.replace("\\\\", "\\");
        return r;
    }
}
