package com.shivarghya.worldnewspaper;

import org.json.JSONArray;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bengali meaning of an English word from Google Translate (no key needed).
 * Gives the main meaning first, then a few other meanings from Google's dictionary, e.g.
 * "trajectory" -> "গতিপথ\nপ্রক্ষেপপথ\nকক্ষপথ" (one meaning per line).
 */
final class Translate {
    private Translate() {}

    static String bengali(String word) throws IOException {
        String w = word.trim();
        // Dictionary results come for the plain word: "Bridge" -> "bridge" (but keep acronyms like NDRF)
        if (!w.equals(w.toUpperCase(Locale.ROOT))) w = w.toLowerCase(Locale.ROOT);
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=bn&dt=t&dt=bd&q="
                + URLEncoder.encode(w, "UTF-8");
        String json = Net.get(url, 1 << 20).text;
        try {
            return parse(json, w);
        } catch (Exception e) {
            throw new IOException("Google sent an unreadable answer");
        }
    }

    /** The whole sentence in Bengali (used to see which meaning fits the story). */
    static String sentence(String text) throws IOException {
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=bn&dt=t&q="
                + URLEncoder.encode(text, "UTF-8");
        try {
            JSONArray segs = new JSONArray(Net.get(url, 1 << 20).text).optJSONArray(0);
            StringBuilder sb = new StringBuilder();
            if (segs != null) for (int i = 0; i < segs.length(); i++) {
                JSONArray seg = segs.optJSONArray(i);
                if (seg != null && !seg.isNull(0)) sb.append(seg.optString(0, ""));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IOException("Google sent an unreadable answer");
        }
    }

    /**
     * Which meaning fits the story: the one that appears in Google's Bengali translation of the whole sentence
     * (Bengali adds endings like -ে, -ের, so "গতিপথ" is found inside "গতিপথে"). -1 if none appears.
     */
    static int bestIndex(List<String> meanings, String sentenceBn) {
        if (sentenceBn == null || sentenceBn.isEmpty()) return -1;
        int best = -1, bestLen = 0;
        for (int i = 0; i < meanings.size(); i++) {
            String m = meanings.get(i).trim();
            if (m.isEmpty()) continue;
            boolean hit = sentenceBn.contains(m);
            if (!hit) {
                // a two-word meaning: its first word is enough if it is long
                String first = m.split("\\s+")[0];
                hit = first.length() >= 3 && sentenceBn.contains(first);
            }
            if (hit && m.length() > bestLen) {
                best = i;
                bestLen = m.length();
            }
        }
        return best;
    }

    static List<String> lines(String meaning) {
        List<String> out = new ArrayList<>();
        if (meaning == null) return out;
        for (String l : meaning.split("\n")) {
            l = l.trim().replaceFirst("^\\d+[.)]\\s*", "");
            if (!l.isEmpty()) out.add(l);
        }
        return out;
    }

    static String parse(String json) throws Exception {
        return parse(json, "");
    }

    /**
     * Real meanings only: Google's dictionary meanings first; its one-line translation is used only when it is not
     * just the English word written in Bengali letters (e.g. "drag" -> "ড্র্যাগ").
     */
    static String parse(String json, String word) throws Exception {
        JSONArray root = new JSONArray(json);
        List<String> out = new ArrayList<>();
        JSONArray dict = root.optJSONArray(1);
        if (dict != null) for (int i = 0; i < dict.length() && i < 3; i++) {
            JSONArray entry = dict.optJSONArray(i);
            if (entry == null) continue;
            JSONArray terms = entry.optJSONArray(1);
            if (terms == null) continue;
            int took = 0;
            for (int k = 0; k < terms.length() && took < 3; k++) {
                String t = terms.optString(k, "").trim();
                if (t.isEmpty() || out.contains(t) || soundsLike(t, word)) continue;
                out.add(t);
                took++;
            }
            if (out.size() >= 5) break;
        }
        StringBuilder main = new StringBuilder();
        JSONArray segs = root.optJSONArray(0);
        if (segs != null) for (int i = 0; i < segs.length(); i++) {
            JSONArray seg = segs.optJSONArray(i);
            if (seg != null && !seg.isNull(0)) main.append(seg.optString(0, ""));
        }
        String m = main.toString().trim();
        if (!m.isEmpty() && !out.contains(m) && !soundsLike(m, word) && !m.equalsIgnoreCase(word)) out.add(0, m);
        return String.join("\n", out.subList(0, Math.min(5, out.size())));
    }

    // ------------------------------------------------------------------ "same word in Bengali letters" test

    private static final String BN = "কখগঘঙচছজঝঞটঠডঢণতথদধনপফবভমযরলশষসহড়ঢ়য়ৎ";
    private static final String[] LAT = {"k", "k", "g", "g", "n", "c", "c", "j", "j", "n", "t", "t", "d", "d", "n", "t",
            "t", "d", "d", "n", "p", "f", "b", "b", "m", "", "r", "l", "s", "s", "s", "h", "r", "r", "", "t"};

    /** Consonant sounds of a Bengali word: "ড্র্যাগ" -> "drg". */
    static String bnSounds(String bn) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bn.length(); i++) {
            int k = BN.indexOf(bn.charAt(i));
            if (k < 0) {
                if (bn.charAt(i) == ' ') sb.append(' ');
                continue;
            }
            String l = LAT[k];
            if (!l.isEmpty() && (sb.length() == 0 || !sb.substring(sb.length() - 1).equals(l))) sb.append(l);
        }
        return sb.toString().trim();
    }

    /** Consonant sounds of an English word: "drag" -> "drg", "chair" -> "cr". */
    static String enSounds(String en) {
        String w = en.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "");
        w = w.replace("tch", "#").replace("ch", "#").replace("dge", "j").replace("dg", "j").replaceAll("g(?=[eiy])", "j")
                .replace("ph", "f").replace("ck", "k").replace("sh", "s").replace("th", "t")
                .replace("x", "ks").replace("q", "k").replace("v", "b").replace("z", "j").replace("w", "")
                .replaceAll("c(?=[eiy])", "s").replace("c", "k").replace("#", "c").replaceAll("[aeiouy]", "");
        StringBuilder sb = new StringBuilder();
        for (char ch : w.toCharArray()) if (sb.length() == 0 || sb.charAt(sb.length() - 1) != ch) sb.append(ch);
        return sb.toString().trim();
    }

    /** True when the Bengali text is only the English word written in Bengali letters. */
    static boolean soundsLike(String bn, String en) {
        if (en == null || en.trim().isEmpty()) return false;
        String b = bnSounds(bn).replace(" ", ""), e = enSounds(en).replace(" ", "");
        if (b.length() < 2 || e.length() < 2) return false;
        if (b.equals(e)) return true;
        // one sound different (k/c, d/t...) still counts for longer words
        if (Math.abs(b.length() - e.length()) > 1 || Math.max(b.length(), e.length()) < 4) return false;
        int[] prev = new int[e.length() + 1], cur = new int[e.length() + 1];
        for (int j = 0; j <= e.length(); j++) prev[j] = j;
        for (int i = 1; i <= b.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= e.length(); j++) {
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (b.charAt(i - 1) == e.charAt(j - 1) ? 0 : 1));
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[e.length()] <= 1;
    }
}
