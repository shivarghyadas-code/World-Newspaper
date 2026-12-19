package com.shivarghya.worldnewspaper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides what is NOT wanted: politics (always), and optionally sports, entertainment,
 * share market / business, crime, plus junk like horoscopes and lottery results.
 */
final class Filter {

    boolean blockSports = true;
    boolean blockEntertainment = true;
    boolean blockBusiness = true;
    boolean blockCrime = true;
    final List<Pattern> extra = new ArrayList<>();

    void setExtraWords(String words) {
        extra.clear();
        if (words == null) return;
        for (String w : words.split("[,;\\n]")) {
            w = w.trim();
            if (w.length() < 2) continue;
            extra.add(Pattern.compile("(?i)\\b" + Pattern.quote(w) + "\\b"));
        }
    }

    // ------------------------------------------------------------------ politics

    /** One of these in a headline = political story. */
    static final Pattern POL_STRONG = Pattern.compile("(?i)\\b(elections?|electoral|polls|exit polls?|bypolls?|by-polls?|poll results?|poll campaign|voters?|voting|votes?|vote bank|ballots?|evms?|manifesto|bjp|trinamool|tmc|cpi ?\\(m\\)|cpi-m|cpim|cpm|aap|shiv sena|ncp|rjd|jd ?\\(u\\)|jdu|bsp|dmk|aiadmk|ysrcp|tdp|brs|nda|upa|india bloc|lok sabha|rajya sabha|parliament|parliamentary|vidhan sabha|legislative assembly|assembly polls?|assembly elections?|assembly session|mlas?|mps|opposition|ruling party|party workers?|party leaders?|party chief|political|politics|politicians?|politically|governor's rule|president's rule|impeach\\w*|no-confidence|coalition|cabinet reshuffle|by-election|ticket to|joins? (?:the )?(?:bjp|tmc|congress|aap)|war|wars|ceasefire|sanctions?|tariffs?|airstrikes?|air strikes?|missile strikes?|geopolitic\\w*|diplomatic|diplomats?|bilateral|summit|treaty|army chief|border row|border dispute|infiltrat\\w*|waqf|caa|nrc|sir exercise|delimitation)\\b");

    /** Each group counts one point. Two points in a headline = political. */
    static final Pattern[] POL_SOFT = {
            Pattern.compile("\\bPMs?\\b|(?i:\\b(prime minister|modi)\\b)"),
            Pattern.compile("\\bCMs?\\b|(?i:\\b(chief minister|mamata|didi)\\b)"),
            Pattern.compile("(?i)\\b(minister|ministers|ministry|mos)\\b"),
            Pattern.compile("(?i)\\b(rahul gandhi|sonia gandhi|priyanka gandhi|amit shah|kejriwal|yogi adityanath|suvendu|abhishek banerjee|nitish kumar|stalin|owaisi|trump|biden|putin|zelensky|netanyahu|xi jinping|kamala harris|shehbaz|munir)\\b"),
            Pattern.compile("(?i)\\b(government|govt|union government|central government|state government|administration)\\b"),
            Pattern.compile("(?i)\\b(slams?|slammed|hits out|lashes out|blames?|blamed|accuses?|accused|alleges?|alleged|demands? resignation|resigns?|resigned|resignation|protests?|protesters?|rally|rallies|dharna|row|controversy|spat|war of words|jibe|attacks? (?:the )?(?:centre|govt|government|state)|questions? (?:the )?(?:centre|govt|government))\\b"),
            Pattern.compile("(?i)\\b(congratulates?|congratulated|hails?|hailed|lauds?|lauded|praises?|praised|greets?|felicitates?)\\b"),
            Pattern.compile("(?i)\\b(governor|president murmu|droupadi murmu|vice president|speaker)\\b"),
            Pattern.compile("(?i)\\b(bill|ordinance|policy|scheme|yojana|budget|announces? (?:ex gratia|compensation)|ex gratia)\\b"),
    };

    /** Blame-game words: a sentence with these is dropped from the saved part. */
    static final Pattern BLAME = Pattern.compile("(?i)\\b(slams?|slammed|hits out|lashes out|blames?|blamed|accuses?|accused|alleges?|alleged|demands? (?:the )?resignation|demanded|opposition|ruling party|jibe|war of words|political)\\b");

    // "Congress" is a party, but also the name of science meetings.
    private static final Pattern NOT_PARTY_CONGRESS = Pattern.compile("(?i)(astronautical|science|scientific|geological|world|international|medical|mathemati\\w*|physics|chemistry|botanical|zoological|space|annual|global) congress");
    private static final Pattern CONGRESS = Pattern.compile("(?i)\\bcongress\\b");

    static boolean strongPolitics(String s) {
        if (POL_STRONG.matcher(s).find()) return true;
        String t = NOT_PARTY_CONGRESS.matcher(s).replaceAll(" ");
        return CONGRESS.matcher(t).find();
    }

    static int softPolitics(String s) {
        int n = 0;
        for (Pattern p : POL_SOFT) if (p.matcher(s).find()) n++;
        return n;
    }

    // ------------------------------------------------------------------ other unwanted news

    static final Pattern SPORTS = Pattern.compile("(?i)\\b(cricket\\w*|ipl|bcci|t20i?|odis?|test match|wickets?|innings|batsman|batter|bowler|football\\w*|fifa|isl|mohun bagan|east bengal fc|hockey|tennis|badminton|olympics?|olympian|world cup|kabaddi|chess|grandmaster|grand slam|tournament|semi-?finals?|quarter-?finals?|final match|kohli|rohit sharma|dhoni|bumrah|messi|ronaldo|goalkeeper|striker|match report|squad|series win|medal tally|athlete|sprinter|wrestl\\w*|boxing|formula 1|f1|grand prix|motogp)\\b");
    static final Pattern ENTERTAINMENT = Pattern.compile("(?i)\\b(bollywood|tollywood|kollywood|box office|actors?|actress\\w*|celebrit\\w*|web series|ott|trailer|teaser|bigg boss|movies?|biopic|new song|music video|album|singers?|rapper|filmmaker|film director|star kids?|wedding|grammys?|oscars?|emmys?|netflix|prime video|hotstar|jiocinema|zee5|tv show|serial|reality show|influencer|instagram post|viral video|fans|fashion|red carpet|shah rukh|salman khan|deepika|alia bhatt)\\b");
    static final Pattern BUSINESS = Pattern.compile("(?i)\\b(sensex|nifty|stock market|share market|stocks|share price|shares (?:rise|fall|jump|slip|surge|tank|rally)|ipo|mutual funds?|market cap|quarterly results|q[1-4] results|net profit|profit|revenue|earnings|dividend|gold (?:price|rate)|silver (?:price|rate)|petrol price|diesel price|rupee|forex|crypto\\w*|bitcoin|funding round|raises \\$|valuation|layoffs?|price in india|launched in india|launch date|smartphones?|discount|buy now|unboxing|review:|specifications|specs)\\b");
    static final Pattern CRIME = Pattern.compile("\\b(SC|HC|FIR|NIA|ED)\\b|(?i)\\b(murder\\w*|rape[sd]?|raping|molest\\w*|sexual assault|kidnap\\w*|abduct\\w*|robbery|robbed|loot(?:ed|ing)?|dacoity|stabbed|shot dead|gunned down|lynch\\w*|terror\\w*|militants?|maoists?|naxal\\w*|police encounter|scam|fraud|extortion|brib\\w*|ed raids?|cbi|drugs? (?:seized|haul)|smuggl\\w*|arrested|arrests|under arrest|absconding|chargesheet|police custody|court|bail|verdict|high court|supreme court|convict\\w*|sentenced|jail|prison|accused|gang|goons|crime|criminal)\\b");
    static final Pattern JUNK = Pattern.compile("(?i)\\b(horoscope|rashifal|zodiac|astrolog\\w*|tarot|lottery|lucky (?:number|colou?r)|numerology|vastu|live updates?|live blog|live:|opinion|editorial|op-ed|sponsored|advertorial|brand ?connect|partner content|quiz|wordle|crossword|recipe|photos:|in pics|watch:|weather today|rain alert|aqi today)\\b");

    /** Why a headline+summary is not wanted, or null if it is fine. */
    String blockReason(String title, String desc) {
        String t = title == null ? "" : title;
        String d = desc == null ? "" : desc;
        if (JUNK.matcher(t).find()) return "junk";
        if (strongPolitics(t)) return "politics";
        if (softPolitics(t) >= 2) return "politics";
        if (countStrong(d) >= 2) return "politics";
        if (blockSports && SPORTS.matcher(t).find()) return "sports";
        if (blockEntertainment && ENTERTAINMENT.matcher(t).find()) return "entertainment";
        if (blockBusiness && BUSINESS.matcher(t).find()) return "business";
        if (blockCrime && CRIME.matcher(t).find()) return "crime";
        for (Pattern p : extra) if (p.matcher(t).find() || p.matcher(d).find()) return "your blocked word";
        return null;
    }

    private static int countStrong(String s) {
        int n = 0;
        Matcher m = POL_STRONG.matcher(s);
        while (m.find()) n++;
        return n;
    }

    /** Is this sentence of an article worth keeping? Drops politics, blame and blocked kinds. */
    boolean sentenceOk(String s) {
        if (strongPolitics(s)) return false;
        if (softPolitics(s) >= 2) return false;
        if (BLAME.matcher(s).find()) return false;
        if (blockSports && SPORTS.matcher(s).find() && Topics.hits(SPORTS, s) >= 2) return false;
        if (blockEntertainment && Topics.hits(ENTERTAINMENT, s) >= 2) return false;
        for (Pattern p : extra) if (p.matcher(s).find()) return false;
        return true;
    }

    // ------------------------------------------------------------------ same story twice

    private static final Set<String> STOP = new HashSet<>();
    static {
        for (String w : ("the a an and or of to in on at for from by with as is are was were be been has have had "
                + "its it this that these those after before over under into amid says said say new news report "
                + "reports latest today know what why how who will can could may more than about up out off his her "
                + "their they them he she we you your our not no all one two three first last").split(" ")) {
            STOP.add(w);
        }
    }

    /** Different words newspapers use for the same thing. */
    private static final java.util.Map<String, String> SYNONYMS = new java.util.HashMap<>();
    static {
        String[][] p = {{"quake", "earthquake"}, {"tremor", "earthquake"}, {"killed", "dead"}, {"died", "dead"},
                {"death", "dead"}, {"die", "dead"}, {"injured", "hurt"}, {"injurie", "hurt"}, {"blaze", "fire"},
                {"derailed", "derail"}, {"derailment", "derail"}, {"collapsed", "collapse"}, {"collapse", "collapse"},
                {"collapses", "collapse"}, {"caves", "collapse"}, {"launched", "launch"}, {"launche", "launch"},
                {"lift", "launch"}, {"liftoff", "launch"}, {"spot", "find"}, {"spots", "find"}, {"found", "find"},
                {"finds", "find"}, {"discover", "find"}, {"discovered", "find"}, {"discovers", "find"}};
        for (String[] x : p) SYNONYMS.put(x[0], x[1]);
    }

    static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        if (s == null) return out;
        for (String w : s.toLowerCase(Locale.ROOT).split("[^a-z0-9\\u0900-\\u0DFF]+")) {
            if (w.length() < 3 || STOP.contains(w)) continue;
            if (w.endsWith("s") && w.length() > 4) w = w.substring(0, w.length() - 1);
            String syn = SYNONYMS.get(w);
            out.add(syn != null ? syn : w);
        }
        return out;
    }

    /** Everyday news words: sharing only these does not make two headlines the same story. */
    private static final Set<String> GENERIC = new HashSet<>(java.util.Arrays.asList(
            "bridge", "building", "flyover", "tunnel", "dam", "road", "highway", "train", "trains", "bus", "car", "truck", "boat", "plane", "flight", "river", "rain", "heavy", "people", "person", "dead", "death", "deaths", "killed", "kill", "injured", "hurt", "toll", "rescue", "rescued", "collapse", "collapsed", "collapses", "fire", "blaze", "flood", "flooding", "earthquake", "quake", "landslide", "cyclone", "storm", "accident", "crash", "derail", "derailed", "nine", "eight", "seven", "six", "five", "four", "three", "two", "ten", "dozen", "several", "many", "india", "indian", "state", "city", "town", "village", "district", "police", "officials", "official", "govt", "government", "year", "old", "new", "day", "week", "morning", "night", "evening", "today", "yesterday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "monday", "least", "plunge", "plunged", "vehicle", "vehicles", "water", "near", "after", "amid"));

    /**
     * Looser than {@link #similar}: used to group different outlets' headlines of ONE story
     * ("Gambhira bridge collapses in Vadodara" and "Vadodara bridge collapse: 9 dead"). They must share a
     * name or place word, so two different bridge collapses are never grouped.
     */
    /** A headline's words, and its names and places (capitalised words like Vadodara, Bihar, ISRO). */
    static final class Sig {
        final Set<String> words;
        final Set<String> names;
        Sig(String title) {
            words = Filter.words(title);
            names = Filter.names(title);
        }
    }

    /** A common word that says nothing about which story it is. */
    static boolean plain(String w) {
        return STOP.contains(w) || GENERIC.contains(w);
    }

    static Set<String> names(String title) {
        Set<String> out = new HashSet<>();
        if (title == null) return out;
        String[] toks = title.split("[^A-Za-z0-9\\u0900-\\u0DFF]+");
        boolean first = true;
        for (String t : toks) {
            if (t.isEmpty()) continue;
            boolean cap = Character.isUpperCase(t.charAt(0));
            if (first) {           // the first word of a headline is capitalised anyway
                first = false;
                if (!t.equals(t.toUpperCase(Locale.ROOT)) || t.length() < 3) continue;
            }
            if (!cap) continue;
            String w = t.toLowerCase(Locale.ROOT);
            if (w.length() < 3 || STOP.contains(w) || GENERIC.contains(w)) continue;
            if (w.endsWith("s") && w.length() > 4) w = w.substring(0, w.length() - 1);
            if (GENERIC.contains(w)) continue;
            out.add(w);
        }
        return out;
    }

    /** Two headlines that both name places or people must share one of them to be the same story. */
    static boolean namesAgree(Sig a, Sig b) {
        if (a.names.isEmpty() || b.names.isEmpty()) return true;
        for (String w : a.names) if (b.names.contains(w) || b.words.contains(w)) return true;
        for (String w : b.names) if (a.words.contains(w)) return true;
        return false;
    }

    /** Same story already saved (stricter). */
    static boolean similar(Sig a, Sig b) {
        return namesAgree(a, b) && similar(a.words, b.words);
    }

    static boolean sameStory(Sig sa, Sig sb) {
        if (!namesAgree(sa, sb)) return false;
        Set<String> a = sa.words, b = sb.words;
        if (similar(a, b)) return true;
        int common = 0, distinct = 0;
        for (String w : a) {
            if (!b.contains(w)) continue;
            common++;
            if (!GENERIC.contains(w) && !w.matches("\\d+")) distinct++;
        }
        int min = Math.min(a.size(), b.size());
        return min > 0 && distinct >= 1 && common >= 3 && common >= min * 0.5;
    }

    /** True when two headlines are about the same story. */
    static boolean similar(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        int common = 0;
        for (String w : a) if (b.contains(w)) common++;
        int min = Math.min(a.size(), b.size());
        int union = a.size() + b.size() - common;
        double jac = (double) common / union;
        double contain = (double) common / min;
        return jac >= 0.5 || (min >= 4 && contain >= 0.7) || (min >= 3 && common >= 3 && contain >= 0.75);
    }
}
