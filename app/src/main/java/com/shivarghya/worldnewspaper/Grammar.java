package com.shivarghya.worldnewspaper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Cross-checks a story's English with LanguageTool (free, no key) and corrects clear mistakes:
 * grammar (verb forms, a/an, agreement), confused words, repeated words, capitals and punctuation.
 * Spelling suggestions are NOT applied, so Indian names and words (lakh, crore, Gambhira) stay as they are.
 */
final class Grammar {
    private Grammar() {}

    private static final String URL = "https://api.languagetool.org/v2/check";
    private static final Set<String> CATEGORIES = new HashSet<>(java.util.Arrays.asList(
            "GRAMMAR", "CONFUSED_WORDS", "CASING", "PUNCTUATION", "TYPOGRAPHY", "REDUNDANCY", "MISC", "SEMANTICS"));
    private static final String[] SKIP_RULES = {"QUOTE", "DASH", "UNIT_SPACE", "MULTIPLICATION", "PLUS_MINUS", "ARROW",
            "WHITESPACE_PARAGRAPH", "OXFORD", "COMMA_PARENTHESIS", "EN_A_VS_AN_NUMBER", "SENTENCE_FRAGMENT",
            "ELLIPSIS", "APOS", "PERCENT", "DOUBLE_PUNCTUATION_QUOTE", "BRITISH", "AMERICAN"};

    static final class Result {
        final List<String> lines;
        final List<String> fixes;    // e.g.  “have flagged” → “had flagged” (verb tense)
        Result(List<String> lines, List<String> fixes) {
            this.lines = lines;
            this.fixes = fixes;
        }
        /** What is saved with the story: "OK" when no mistakes were found, else one fix per line. */
        String note() {
            return fixes.isEmpty() ? "OK" : String.join("\n", fixes);
        }
    }

    static Result check(List<String> original) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String l : original) lines.add(tidy(l));
        String text = String.join("\n", lines);
        if (text.trim().isEmpty()) return new Result(lines, new ArrayList<>());
        String resp = Net.postForm(URL, "language=en-GB&text=" + URLEncoder.encode(text, "UTF-8"));
        List<Object[]> edits = new ArrayList<>();     // {offset, length, replacement, reason}
        try {
            JSONArray ms = new JSONObject(resp).optJSONArray("matches");
            if (ms != null) for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.getJSONObject(i);
                JSONObject rule = m.optJSONObject("rule");
                if (rule == null) continue;
                JSONObject cat = rule.optJSONObject("category");
                String catId = cat == null ? "" : cat.optString("id", "");
                String ruleId = rule.optString("id", "");
                if (!CATEGORIES.contains(catId)) continue;
                boolean skip = false;
                for (String s : SKIP_RULES) if (ruleId.toUpperCase(Locale.ROOT).contains(s)) { skip = true; break; }
                if (skip) continue;
                JSONArray reps = m.optJSONArray("replacements");
                if (reps == null || reps.length() == 0) continue;
                int off = m.optInt("offset", -1), len = m.optInt("length", 0);
                if (off < 0 || off + len > text.length()) continue;
                String wrong = text.substring(off, off + len);
                if (wrong.contains("\n")) continue;
                String rep = reps.getJSONObject(0).optString("value", null);
                if (rep == null || rep.contains("\n") || rep.equals(wrong)) continue;
                // never touch names: changing the letters of one capitalised word is only a spelling guess
                boolean oneName = !wrong.isEmpty() && !wrong.contains(" ") && Character.isUpperCase(wrong.charAt(0))
                        && !rep.equalsIgnoreCase(wrong);
                if (oneName && !catId.equals("GRAMMAR") && !catId.equals("CONFUSED_WORDS")) continue;
                String reason = m.optString("shortMessage", "");
                if (reason.isEmpty()) reason = rule.optString("description", m.optString("message", ""));
                edits.add(new Object[]{off, len, rep, reason});
            }
        } catch (Exception e) {
            throw new IOException("The grammar checker sent an unreadable answer");
        }
        // apply from the end so the earlier positions stay right; skip overlapping fixes
        Collections.sort(edits, (a, b) -> Integer.compare((Integer) b[0], (Integer) a[0]));
        StringBuilder sb = new StringBuilder(text);
        List<String> fixes = new ArrayList<>();
        int limit = Integer.MAX_VALUE;
        for (Object[] e : edits) {
            int off = (Integer) e[0], len = (Integer) e[1];
            if (off + len > limit) continue;
            String wrong = text.substring(off, off + len);
            String rep = (String) e[2];
            sb.replace(off, off + len, rep);
            limit = off;
            fixes.add(0, "“" + context(text, off, len, wrong) + "” → “" + context(text, off, len, rep)
                    + "”" + (((String) e[3]).isEmpty() ? "" : " (" + e[3] + ")"));
        }
        List<String> out = new ArrayList<>(java.util.Arrays.asList(sb.toString().split("\n", -1)));
        if (out.size() != lines.size()) return new Result(lines, new ArrayList<>());   // something went odd: keep the original
        return new Result(out, fixes);
    }

    /** The fixed words with a word on each side, so the change is easy to see. */
    private static String context(String text, int off, int len, String middle) {
        int a = off, b = off + len;
        int words = 0;
        while (a > 0 && text.charAt(a - 1) != '\n') {
            if (text.charAt(a - 1) == ' ' && ++words > 1) break;
            a--;
        }
        words = 0;
        while (b < text.length() && text.charAt(b) != '\n') {
            if (text.charAt(b) == ' ' && ++words > 1) break;
            b++;
        }
        return (text.substring(a, off) + middle + text.substring(off + len, b)).trim();
    }

    /** Small fixes done on the phone itself: spaces, a capital at the start, a full stop at the end. */
    static String tidy(String s) {
        String t = s.replaceAll("\\s{2,}", " ").replaceAll("\\s+([,.;:!?])", "$1").trim();
        if (t.isEmpty()) return t;
        if (Character.isLowerCase(t.charAt(0))) t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        char last = t.charAt(t.length() - 1);
        if (Character.isLetterOrDigit(last)) t = t + ".";
        return t;
    }
}
