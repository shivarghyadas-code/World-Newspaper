package com.shivarghya.worldnewspaper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tests that a story is genuine news before it is saved:
 *  1. who reported it: official bodies and well-known newspapers, agencies and science sites are trusted;
 *     unknown websites are not;
 *  2. incidents (and sports / my topics) must be reported by at least two different outlets, at least one trusted;
 *  3. warning signs ("viral", "fake", "rumour", "fact check", "hoax"...) reject a story.
 */
final class Verify {
    private Verify() {}

    static final int UNKNOWN = 0, TRUSTED = 1, OFFICIAL = 2;

    private static final String[] OFFICIAL_NAMES = {
            "nasa", "isro", "esa", "european space agency", "pib", "press information bureau", "imd",
            "india meteorological", "ndma", "drdo", "icmr", "csir", "who", "world health organization",
            "noaa", "usgs", "jaxa", "olympics.com", "icc", "fifa", "bcci",
    };

    private static final String[] TRUSTED_NAMES = {
            // India
            "the hindu", "hindu businessline", "indian express", "new indian express", "hindustan times",
            "times of india", "ndtv", "india today", "the telegraph", "telegraph india", "deccan herald",
            "deccan chronicle", "the tribune", "tribune india", "news18", "livemint", "mint", "business standard",
            "the print", "theprint", "scroll", "firstpost", "economic times", "the statesman", "anandabazar",
            "dd news", "all india radio", "akashvani", "pti", "press trust of india", "ani", "ians", "wion",
            "down to earth", "frontline", "outlook", "onmanorama", "the quint", "millennium post",
            "sangbad pratidin", "abp", "zee news", "the federal", "moneycontrol", "the week", "mathrubhumi",
            "manorama", "the new indian express", "republic world", "news9", "times now", "aaj tak",
            // world
            "reuters", "associated press", "ap news", "bbc", "cnn", "the guardian", "new york times",
            "washington post", "al jazeera", "bloomberg", "the independent", "sky news", "abc news", "npr",
            "cbs news", "nbc news", "the economist", "financial times", "afp", "dw", "france 24",
            // science and technology
            "nature", "science", "scientific american", "new scientist", "national geographic", "space.com",
            "sciencedaily", "phys.org", "techxplore", "medicalxpress", "live science", "smithsonian",
            "ars technica", "wired", "mit technology review", "the verge", "spaceflight now", "universe today",
            "sky & telescope", "eos", "the conversation", "science alert", "sciencealert", "popular science",
            // sports
            "espn", "espncricinfo", "cricbuzz", "sportstar", "sky sports", "goal.com", "olympics",
            "cricket.com.au", "wisden", "the athletic", "khel now",
    };

    /** Plain words that are also outlet names: they count only when the outlet's name is exactly that. */
    private static final Set<String> EXACT_ONLY = new java.util.HashSet<>(java.util.Arrays.asList(
            "nature", "science", "mint", "scroll", "outlook", "eos", "frontline", "olympics", "ani", "abp",
            "the week", "the federal", "wired", "dw", "npr", "afp", "the conversation", "who", "esa", "icc",
            "imd", "pib", "the print", "the quint", "the hindu", "bbc", "cnn", "pti", "ians", "nasa", "isro"));

    static int trust(String source) {
        String plain = source.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.&]+", " ").trim();
        String s = " " + plain + " ";
        for (String n : OFFICIAL_NAMES) if (matches(plain, s, n)) return OFFICIAL;
        for (String n : TRUSTED_NAMES) if (matches(plain, s, n)) return TRUSTED;
        return UNKNOWN;
    }

    private static boolean matches(String plain, String spaced, String name) {
        if (plain.equals(name)) return true;
        boolean generic = EXACT_ONLY.contains(name) && !name.matches("bbc|cnn|pti|ians|nasa|isro|the hindu|pib|imd");
        if (generic) return false;
        return spaced.contains(" " + name + " ") || plain.startsWith(name);
    }

    static final Pattern RED_FLAGS = Pattern.compile("(?i)\\b(viral|fake|hoax|rumou?rs?|fact[- ]?check\\w*|misleading|"
            + "debunk\\w*|conspiracy|shocking|you won'?t believe|miracle|whatsapp forward|unverified|doomsday|"
            + "end of the world|psychic|prophec\\w*|baba vanga|nostradamus|alien spaceship|ufo sighting|"
            + "satire|parody|april fool)\\b|!{2,}|\\?{2,}");

    /** A headline (or first lines) with warning signs of a rumour, fake or unproven claim. */
    static boolean redFlag(String text) {
        return text != null && RED_FLAGS.matcher(text).find();
    }

    /** Topics where one trusted report is not enough: another outlet must confirm. */
    static boolean needsTwo(String topic) {
        return topic.equals(Topics.INCIDENT) || topic.equals(Topics.SPORTS) || topic.equals(Topics.MINE);
    }

    /**
     * @param sources every outlet that reported this story (first = the main report)
     * @return the "Checked" line to show, or null when the story could not be confirmed as genuine
     */
    static String check(String topic, List<String> sources) {
        Set<String> uniq = new LinkedHashSet<>();
        for (String s : sources) if (s != null && !s.trim().isEmpty()) uniq.add(s.trim());
        List<String> official = new ArrayList<>(), trusted = new ArrayList<>();
        for (String s : uniq) {
            int t = trust(s);
            if (t == OFFICIAL) official.add(s);
            else if (t == TRUSTED) trusted.add(s);
        }
        if (!official.isEmpty()) {
            return "Official source: " + list(official) + (uniq.size() > 1 ? " • " + uniq.size() + " reports" : "");
        }
        int good = trusted.size();
        if (needsTwo(topic)) {
            if (good >= 2 || (good == 1 && uniq.size() >= 2)) return "Reported by " + list(new ArrayList<>(uniq));
            return null;
        }
        if (good >= 1) return (uniq.size() > 1 ? "Reported by " : "Trusted source: ") + list(new ArrayList<>(uniq));
        return null;
    }

    private static String list(List<String> s) {
        if (s.size() <= 3) return String.join(", ", s);
        return String.join(", ", s.subList(0, 3)) + " and " + (s.size() - 3) + " more";
    }
}
