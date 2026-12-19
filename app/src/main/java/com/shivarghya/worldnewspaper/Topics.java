package com.shivarghya.worldnewspaper;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** The kinds of news the app collects, and where it looks for each kind. */
final class Topics {
    private Topics() {}

    static final String SPACE = "space";
    static final String SCIENCE = "science";
    static final String TECH = "tech";
    static final String NATURE = "nature";
    static final String INCIDENT = "incident";
    static final String HEALTH = "health";
    static final String SPORTS = "sports";
    static final String MINE = "mine";
    /** Your own research (the 🔎 Research screen); never part of the daily collection. */
    static final String RESEARCH = "research";

    // kinds of news that are switched on with the turned-round switches in Settings (on = saved)
    static final String FILMS = "films";
    static final String BUSINESS = "business";
    static final String CRIME = "crime";
    static final String KOLKATA = "kolkata";

    // ------------------------------------------------------------------ the newspapers (World Newspaper)
    // In this app the "topic" of a saved article is the newspaper it came from (its id in Papers).

    /** Every newspaper, in the order shown in the ☰ menu and in Settings. */
    static final String[] ALL = Papers.ids();
    static final String[] COLLECT = ALL;

    static boolean isPaper(String id) {
        return Papers.get(id) != null;
    }

    static String name(String id) {
        Papers.Paper p = Papers.get(id);
        return p != null ? p.name : oldName(id);
    }

    static String shortName(String id) {
        Papers.Paper p = Papers.get(id);
        return p != null ? p.shortName : oldShortName(id);
    }

    static String emoji(String id) {
        Papers.Paper p = Papers.get(id);
        return p != null ? Papers.flag(p.country) : oldEmoji(id);
    }

    static int color(String id) {
        Papers.Paper p = Papers.get(id);
        return p != null ? p.color : oldColor(id);
    }

    static boolean defaultOn(String id) {
        Papers.Paper p = Papers.get(id);
        return p != null ? p.on : oldDefaultOn(id);
    }

    /** Google News list of everything one newspaper published in the last day (used when its own feeds can't be read). */
    static String paperSearch(Papers.Paper p) {
        String hl = "en-US", gl = "US";
        if ("IN".equals(p.country)) { hl = "en-IN"; gl = "IN"; }
        else if ("GB".equals(p.country)) { hl = "en-GB"; gl = "GB"; }
        else if ("AU".equals(p.country)) { hl = "en-AU"; gl = "AU"; }
        else if ("CA".equals(p.country)) { hl = "en-CA"; gl = "CA"; }
        try {
            return "https://news.google.com/rss/search?q=" + URLEncoder.encode("site:" + p.domain + " when:1d", "UTF-8")
                    + "&hl=" + hl + "&gl=" + gl + "&ceid=" + gl + ":" + hl.substring(0, 2);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ the old Knowledge News topics (kept for 🔎 Research)

    static final String[] OLD_ALL = {SPACE, SCIENCE, TECH, NATURE, INCIDENT, SPORTS, HEALTH, MINE};
    /** Every topic that can be collected and shown in the ☰ menu (when its switch is on). */
    static final String[] OLD_COLLECT = {SPACE, SCIENCE, TECH, NATURE, INCIDENT, KOLKATA, SPORTS, HEALTH, FILMS, BUSINESS, CRIME, MINE};

    /** Kolkata and West Bengal places, for filing local stories under the Kolkata topic. */
    static final Pattern KW_BENGAL = Pattern.compile("(?i)\\b(kolkata|calcutta|west bengal|bengal's|howrah|hooghly|sealdah|salt lake|bidhannagar|new town|durgapur|asansol|siliguri|darjeeling|kalimpong|jalpaiguri|cooch behar|malda|murshidabad|nadia|krishnanagar|burdwan|bardhaman|bankura|purulia|midnapore|medinipur|digha|haldia|sundarbans|barrackpore|dum dum|kharagpur|bolpur|santiniketan)\\b");

    static String oldName(String id) {
        switch (id) {
            case SPACE: return "Space & ISRO/NASA";
            case SCIENCE: return "Science & discoveries";
            case TECH: return "Technology & inventions";
            case NATURE: return "Environment & nature";
            case INCIDENT: return "Incidents & disasters";
            case HEALTH: return "Health & medical research";
            case SPORTS: return "Sports";
            case MINE: return "My topics";
            case FILMS: return "Films & celebrities";
            case BUSINESS: return "Share market & business";
            case CRIME: return "Crime & court cases";
            case KOLKATA: return "Kolkata & West Bengal";
            case RESEARCH: return "My research";
            default: return id;
        }
    }

    static String oldShortName(String id) {
        switch (id) {
            case SPACE: return "Space";
            case SCIENCE: return "Science";
            case TECH: return "Tech";
            case NATURE: return "Nature";
            case INCIDENT: return "Incidents";
            case HEALTH: return "Health";
            case SPORTS: return "Sports";
            case MINE: return "My topics";
            case FILMS: return "Films";
            case BUSINESS: return "Business";
            case CRIME: return "Crime";
            case KOLKATA: return "Kolkata";
            case RESEARCH: return "Research";
            default: return id;
        }
    }

    static String oldEmoji(String id) {
        switch (id) {
            case SPACE: return "🚀";      // rocket
            case SCIENCE: return "🔬";    // microscope
            case TECH: return "⚙️";       // gear
            case NATURE: return "🌿";     // herb
            case INCIDENT: return "⚠️";   // warning
            case HEALTH: return "\uD83E\uDE7A";     // stethoscope
            case SPORTS: return "\uD83C\uDFCF";     // cricket
            case MINE: return "⭐";             // star
            case FILMS: return "\uD83C\uDFAC";     // clapper board
            case BUSINESS: return "\uD83D\uDCC8";  // chart
            case CRIME: return "\uD83D\uDE94";     // police car
            case KOLKATA: return "\uD83C\uDFD9\uFE0F"; // city
            case RESEARCH: return "\uD83D\uDD0E";  // magnifier
            default: return "📰";         // newspaper
        }
    }

    static int oldColor(String id) {
        switch (id) {
            case SPACE: return 0xFF4F46E5;
            case SCIENCE: return 0xFF0284C7;
            case TECH: return 0xFF7C3AED;
            case NATURE: return 0xFF16A34A;
            case INCIDENT: return 0xFFDC2626;
            case HEALTH: return 0xFFDB2777;
            case SPORTS: return 0xFF0891B2;
            case MINE: return 0xFFEA580C;
            case FILMS: return 0xFFC026D3;
            case BUSINESS: return 0xFF059669;
            case CRIME: return 0xFF9F1239;
            case KOLKATA: return 0xFFB45309;
            case RESEARCH: return 0xFF0D9488;
            default: return 0xFF475569;
        }
    }

    static boolean oldDefaultOn(String id) {
        return !HEALTH.equals(id);
    }

    /** One place to read news from. */
    static final class Source {
        final String name;
        final String url;
        final String topic;     // default topic for its stories
        final boolean google;   // Google News search: links need resolving, titles end in " - Publisher"

        Source(String name, String url, String topic, boolean google) {
            this.name = name;
            this.url = url;
            this.topic = topic;
            this.google = google;
        }
    }

    /** Google News search feed for India in English, limited to the last two days. */
    /** Google News search with no date limit (for research). */
    static String gnewsAny(String query) {
        try {
            return "https://news.google.com/rss/search?q=" + URLEncoder.encode(query, "UTF-8") + "&hl=en-IN&gl=IN&ceid=IN:en";
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static String gnews(String query) {
        try {
            return "https://news.google.com/rss/search?q=" + URLEncoder.encode(query + " when:2d", "UTF-8")
                    + "&hl=en-IN&gl=IN&ceid=IN:en";
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Source g(String topic, String q) {
        return new Source("Google News", gnews(q), topic, true);
    }

    static List<Source> sources(String topic, boolean bengal, String myWords) {
        List<Source> s = new ArrayList<>();
        switch (topic) {
            case SPACE:
                s.add(g(SPACE, "ISRO OR Chandrayaan OR Gaganyaan OR \"Aditya-L1\" OR Shukrayaan OR NISAR OR PSLV OR LVM3"));
                s.add(g(SPACE, "NASA OR \"space mission\" OR telescope OR asteroid OR exoplanet OR astronauts"));
                s.add(new Source("NASA", "https://www.nasa.gov/news-release/feed/", SPACE, false));
                s.add(new Source("Space.com", "https://www.space.com/feeds/all", SPACE, false));
                break;
            case SCIENCE:
                s.add(g(SCIENCE, "\"scientists discover\" OR \"study finds\" OR \"researchers found\" OR \"new study\""));
                s.add(g(SCIENCE, "IIT researchers OR IISc OR \"Indian scientists\" OR CSIR discovery"));
                s.add(new Source("ScienceDaily", "https://www.sciencedaily.com/rss/top/science.xml", SCIENCE, false));
                s.add(new Source("Phys.org", "https://phys.org/rss-feed/", SCIENCE, false));
                s.add(new Source("The Hindu", "https://www.thehindu.com/sci-tech/science/feeder/default.rss", SCIENCE, false));
                break;
            case TECH:
                s.add(g(TECH, "DRDO successfully OR \"flight test\" OR \"test-fired\" OR indigenous technology"));
                s.add(g(TECH, "breakthrough technology OR invention OR \"quantum computer\" OR \"new battery\" OR robot research"));
                s.add(new Source("TechXplore", "https://techxplore.com/rss-feed/", TECH, false));
                break;
            case NATURE:
                s.add(g(NATURE, "\"new species\" OR wildlife OR glacier OR biodiversity OR \"climate change\" study"));
                s.add(g(NATURE, "Sundarbans OR \"tiger census\" OR \"forest cover\" OR \"Western Ghats\" OR mangroves"));
                s.add(new Source("ScienceDaily", "https://www.sciencedaily.com/rss/earth_climate.xml", NATURE, false));
                break;
            case INCIDENT:
                s.add(g(INCIDENT, "\"bridge collapse\" OR \"bridge collapsed\" OR \"building collapse\" OR \"tunnel collapse\" OR \"dam breach\""));
                s.add(g(INCIDENT, "\"train accident\" OR derailment OR derailed OR \"plane crash\" OR \"bus accident\" OR \"boat capsized\""));
                s.add(g(INCIDENT, "earthquake OR landslide OR flood OR cyclone OR cloudburst OR avalanche"));
                s.add(g(INCIDENT, "fire OR explosion OR \"gas leak\" OR stampede dead OR killed OR injured"));
                break;
            case KOLKATA:
                s.add(g(KOLKATA, "Kolkata OR \"West Bengal\" collapse OR fire OR accident OR derailed OR flood"));
                s.add(g(KOLKATA, "Kolkata OR Howrah OR Siliguri OR Durgapur OR Darjeeling fire OR accident OR collapse OR landslide"));
                break;
            case FILMS:
                s.add(g(FILMS, "Bollywood OR Tollywood OR \"box office\" OR film OR movie release OR actor OR actress"));
                s.add(g(FILMS, "\"National Film Awards\" OR Oscars OR \"film festival\" OR celebrity OR \"web series\""));
                break;
            case BUSINESS:
                s.add(g(BUSINESS, "Sensex OR Nifty OR \"share market\" OR \"stock market\" OR RBI OR rupee"));
                s.add(g(BUSINESS, "\"launched in India\" OR smartphone launch OR startup OR company results OR price cut"));
                break;
            case CRIME:
                s.add(g(CRIME, "\"Supreme Court\" OR \"High Court\" verdict OR judgment OR ruling"));
                s.add(g(CRIME, "arrested OR police OR CBI OR \"cyber fraud\" OR scam OR murder case"));
                break;
            case HEALTH:
                s.add(g(HEALTH, "\"medical research\" OR \"new treatment\" OR ICMR study OR \"clinical trial\" results"));
                s.add(new Source("ScienceDaily", "https://www.sciencedaily.com/rss/health_medicine.xml", HEALTH, false));
                break;
            case SPORTS:
                s.add(g(SPORTS, "India cricket OR \"Team India\" OR BCCI OR IPL OR \"Ranji Trophy\" OR WPL"));
                s.add(g(SPORTS, "football OR ISL OR \"Mohun Bagan\" OR \"East Bengal\" OR FIFA OR \"Champions League\""));
                s.add(g(SPORTS, "Olympics OR athletics OR badminton OR hockey OR chess OR tennis OR wrestling India"));
                break;
            case MINE:
                String q = myQuery(myWords);
                if (!q.isEmpty()) s.add(g(MINE, q));
                break;
            default:
                break;
        }
        return s;
    }

    /** "Gaganyaan, black hole" becomes: Gaganyaan OR "black hole" */
    static String myQuery(String words) {
        if (words == null) return "";
        StringBuilder q = new StringBuilder();
        for (String w : words.split("[,;\\n]")) {
            w = w.trim().replace("\"", "");
            if (w.isEmpty()) continue;
            if (q.length() > 0) q.append(" OR ");
            q.append(w.contains(" ") ? "\"" + w + "\"" : w);
        }
        return q.toString();
    }

    // ------------------------------------------------------------------ sorting stories into topics

    static final Pattern KW_SPACE = Pattern.compile("(?i)\\b(isro|nasa|esa|jaxa|spacex|chandrayaan|gaganyaan|aditya-?l1|mangalyaan|shukrayaan|nisar|pslv|gslv|lvm3|sslv|rocket|satellites?|orbit\\w*|moon|lunar|mars|martian|jupiter|saturn|venus|mercury|uranus|neptune|pluto|comets?|asteroids?|meteor\\w*|galax\\w*|stars?|stellar|telescopes?|astronauts?|cosmonauts?|cosmic|cosmos|universe|black holes?|exoplanets?|planets?|planetary|solar|sun's|sunspots?|eclipse|nebula|supernova|spacecraft|space station|iss|spacewalk|launch pad|sriharikota|hubble|webb|jwst|astronom\\w*|astrophysic\\w*)\\b");
    static final Pattern KW_NATURE = Pattern.compile("(?i)\\b(climate|glaciers?|species|wildlife|forests?|oceans?|seas?|corals?|biodiversity|tigers?|elephants?|leopards?|rhinos?|birds?|whales?|dolphins?|sharks?|insects?|bees|pollution|emissions?|carbon|greenhouse|rainforests?|extinct\\w*|ecosystems?|mangroves?|sundarbans|wetlands?|rivers?|himalaya\\w*|monsoon|ice sheets?|arctic|antarctic\\w*|permafrost|environment\\w*|plants?|trees?|soil|drought)\\b");
    static final Pattern KW_TECH = Pattern.compile("(?i)\\b(ai|artificial intelligence|machine learning|robots?|robotic\\w*|quantum|chips?|semiconductors?|batter(?:y|ies)|drdo|missiles?|drones?|computers?|computing|software|algorithm\\w*|6g|5g|engineer\\w*|inventions?|invented|devices?|lasers?|3d print\\w*|sensors?|electric vehicles?|ev|hydrogen|solar cells?|nuclear reactor|fusion|supercomputer|microchip|transistor\\w*|wearable|prototype)\\b");
    static final Pattern KW_HEALTH = Pattern.compile("(?i)\\b(vaccines?|cancer|tumou?rs?|disease\\w*|medical|medicine|health|treatment|therapy|virus\\w*|bacteri\\w*|infection\\w*|brain|heart|diabetes|patients?|clinical|hospital|doctors?|antibiotic\\w*|genes?|genetic\\w*|dna|protein\\w*|cells?|alzheimer\\w*|dementia|obesity|sleep)\\b");
    static final Pattern KW_SCIENCE = Pattern.compile("(?i)\\b(scientists?|researchers?|study|studies|research|discover\\w*|physic\\w*|chemi\\w*|biolog\\w*|fossils?|dinosaurs?|archaeolog\\w*|ancient|molecules?|atoms?|particles?|quantum|experiment\\w*|evolution|mathemati\\w*|iit|iisc|csir)\\b");
    static final Pattern KW_INCIDENT = Pattern.compile("(?i)\\b(collaps\\w*|caves? in|caved in|derail\\w*|crash\\w*|earthquakes?|quakes?|tremors?|landslides?|landslips?|floods?|flooding|flooded|cyclones?|cloudbursts?|avalanches?|tsunami|volcan\\w*|eruptions?|fires?|blaze|explosions?|exploded?|blasts?|gas leak|stampede|accidents?|capsiz\\w*|sank|sinks|drown\\w*|mishaps?|tragedy|disasters?|storms?|lightning|heatwaves?|cold wave|rescue\\w*|trapped|killed|dead|deaths?|injured|casualties|toll|caught fire|burnt|gutted)\\b");

    static int hits(Pattern p, String text) {
        int n = 0;
        java.util.regex.Matcher m = p.matcher(text);
        while (m.find()) n++;
        return n;
    }

    /**
     * Which topic a story from a general science feed belongs to. Title words count three times as
     * much as summary words. Returns the feed's own topic when nothing stands out.
     */
    static String classify(String title, String desc, String fallback) {
        String[] ids = {SPACE, NATURE, TECH, HEALTH, SCIENCE};
        Pattern[] ps = {KW_SPACE, KW_NATURE, KW_TECH, KW_HEALTH, KW_SCIENCE};
        String best = fallback;
        int bestScore = 0;
        for (int i = 0; i < ids.length; i++) {
            int sc = hits(ps[i], title) * 3 + Math.min(4, hits(ps[i], desc));
            if (ids[i].equals(SCIENCE)) sc -= 1;   // "science" is the catch-all, so it must win clearly
            if (sc > bestScore) {
                bestScore = sc;
                best = ids[i];
            }
        }
        return bestScore >= 3 ? best : fallback;
    }

    /** Bonus for stories about India, so ISRO beats a far-away local story when space is limited. */
    static final Pattern INDIA = Pattern.compile("(?i)\\b(india\\w*|isro|iit\\w*|iisc|drdo|csir|kolkata|bengal|delhi|mumbai|chennai|bengaluru|hyderabad|odisha|assam|bihar|kerala|himachal|uttarakhand|sikkim)\\b");
}
