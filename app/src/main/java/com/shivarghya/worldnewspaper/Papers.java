package com.shivarghya.worldnewspaper;

/** Every newspaper the app can bring in (made from papers.json by tools/gen_papers.py - edit that file, not this one). */
final class Papers {
    private Papers() {}

    static final class Paper {
        final String id, name, shortName, country, domain;
        final int color;
        final boolean on;
        /** {section name, the paper's own feed for that section} */
        final String[][] sections;

        Paper(String id, String name, String shortName, String country, String domain, int color, boolean on, String[][] sections) {
            this.id = id; this.name = name; this.shortName = shortName; this.country = country;
            this.domain = domain; this.color = color; this.on = on; this.sections = sections;
        }
    }

    static final Paper[] ALL = {
        new Paper("toi", "The Times of India", "Times of India", "IN", "timesofindia.indiatimes.com", 0xFFB91C1C, true, new String[][]{{"Top stories", "https://timesofindia.indiatimes.com/rssfeedstopstories.cms"}, {"India", "https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms"}, {"World", "https://timesofindia.indiatimes.com/rssfeeds/296589292.cms"}, {"Business", "https://timesofindia.indiatimes.com/rssfeeds/1898055.cms"}, {"Sports", "https://timesofindia.indiatimes.com/rssfeeds/4719148.cms"}, {"Science", "https://timesofindia.indiatimes.com/rssfeeds/-2128672765.cms"}, {"Tech", "https://timesofindia.indiatimes.com/rssfeeds/66949542.cms"}, {"Kolkata", "https://timesofindia.indiatimes.com/rssfeeds/-2128830821.cms"}, {"Education", "https://timesofindia.indiatimes.com/rssfeeds/913168846.cms"}}),
        new Paper("hindu", "The Hindu", "The Hindu", "IN", "thehindu.com", 0xFF1E3A8A, true, new String[][]{{"Front page", "https://www.thehindu.com/feeder/default.rss"}, {"National", "https://www.thehindu.com/news/national/feeder/default.rss"}, {"International", "https://www.thehindu.com/news/international/feeder/default.rss"}, {"Business", "https://www.thehindu.com/business/feeder/default.rss"}, {"Sport", "https://www.thehindu.com/sport/feeder/default.rss"}, {"Sci-Tech", "https://www.thehindu.com/sci-tech/feeder/default.rss"}, {"Editorial", "https://www.thehindu.com/opinion/editorial/feeder/default.rss"}, {"Kolkata", "https://www.thehindu.com/news/cities/kolkata/feeder/default.rss"}, {"Education", "https://www.thehindu.com/education/feeder/default.rss"}}),
        new Paper("ie", "The Indian Express", "Indian Express", "IN", "indianexpress.com", 0xFFC2410C, true, new String[][]{{"Front page", "https://indianexpress.com/feed/"}, {"India", "https://indianexpress.com/section/india/feed/"}, {"World", "https://indianexpress.com/section/world/feed/"}, {"Business", "https://indianexpress.com/section/business/feed/"}, {"Sports", "https://indianexpress.com/section/sports/feed/"}, {"Technology", "https://indianexpress.com/section/technology/feed/"}, {"Explained", "https://indianexpress.com/section/explained/feed/"}, {"Editorials", "https://indianexpress.com/section/opinion/editorials/feed/"}, {"Kolkata", "https://indianexpress.com/section/cities/kolkata/feed/"}}),
        new Paper("telegraph_in", "The Telegraph (India)", "Telegraph India", "IN", "telegraphindia.com", 0xFF0F172A, true, new String[][]{}),
        new Paper("ht", "Hindustan Times", "Hindustan Times", "IN", "hindustantimes.com", 0xFF0369A1, false, new String[][]{{"Top news", "https://www.hindustantimes.com/feeds/rss/topnews/rssfeed.xml"}, {"India", "https://www.hindustantimes.com/feeds/rss/india-news/rssfeed.xml"}, {"World", "https://www.hindustantimes.com/feeds/rss/world-news/rssfeed.xml"}, {"Business", "https://www.hindustantimes.com/feeds/rss/business/rssfeed.xml"}, {"Sports", "https://www.hindustantimes.com/feeds/rss/sports/rssfeed.xml"}, {"Science", "https://www.hindustantimes.com/feeds/rss/science/rssfeed.xml"}, {"Kolkata", "https://www.hindustantimes.com/feeds/rss/cities/kolkata-news/rssfeed.xml"}, {"Opinion", "https://www.hindustantimes.com/feeds/rss/opinion/rssfeed.xml"}}),
        new Paper("statesman", "The Statesman", "Statesman", "IN", "thestatesman.com", 0xFF7C2D12, false, new String[][]{}),
        new Paper("et", "The Economic Times", "Economic Times", "IN", "economictimes.indiatimes.com", 0xFF9A3412, false, new String[][]{{"Top stories", "https://economictimes.indiatimes.com/rssfeedstopstories.cms"}, {"Economy", "https://economictimes.indiatimes.com/news/economy/rssfeeds/1373380680.cms"}, {"Markets", "https://economictimes.indiatimes.com/markets/rssfeeds/1977021501.cms"}, {"Tech", "https://economictimes.indiatimes.com/tech/rssfeeds/13357270.cms"}}),
        new Paper("mint", "Mint", "Mint", "IN", "livemint.com", 0xFFEA580C, false, new String[][]{{"News", "https://www.livemint.com/rss/news"}, {"Markets", "https://www.livemint.com/rss/markets"}, {"Companies", "https://www.livemint.com/rss/companies"}, {"Technology", "https://www.livemint.com/rss/technology"}, {"Opinion", "https://www.livemint.com/rss/opinion"}}),
        new Paper("deccan", "Deccan Herald", "Deccan Herald", "IN", "deccanherald.com", 0xFF15803D, false, new String[][]{}),
        new Paper("tribune", "The Tribune", "Tribune", "IN", "tribuneindia.com", 0xFF1D4ED8, false, new String[][]{}),
        new Paper("bs", "Business Standard", "Business Standard", "IN", "business-standard.com", 0xFFB45309, false, new String[][]{}),
        new Paper("nyt", "The New York Times", "New York Times", "US", "nytimes.com", 0xFF111827, true, new String[][]{{"Front page", "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml"}, {"World", "https://rss.nytimes.com/services/xml/rss/nyt/World.xml"}, {"U.S.", "https://rss.nytimes.com/services/xml/rss/nyt/US.xml"}, {"Business", "https://rss.nytimes.com/services/xml/rss/nyt/Business.xml"}, {"Technology", "https://rss.nytimes.com/services/xml/rss/nyt/Technology.xml"}, {"Science", "https://rss.nytimes.com/services/xml/rss/nyt/Science.xml"}, {"Health", "https://rss.nytimes.com/services/xml/rss/nyt/Health.xml"}, {"Sports", "https://rss.nytimes.com/services/xml/rss/nyt/Sports.xml"}, {"Opinion", "https://rss.nytimes.com/services/xml/rss/nyt/Opinion.xml"}}),
        new Paper("wapo", "The Washington Post", "Washington Post", "US", "washingtonpost.com", 0xFF1F2937, false, new String[][]{{"World", "https://feeds.washingtonpost.com/rss/world"}, {"National", "https://feeds.washingtonpost.com/rss/national"}, {"Business", "https://feeds.washingtonpost.com/rss/business"}, {"Sports", "https://feeds.washingtonpost.com/rss/sports"}, {"Opinions", "https://feeds.washingtonpost.com/rss/opinions"}}),
        new Paper("wsj", "The Wall Street Journal", "Wall Street Journal", "US", "wsj.com", 0xFF374151, false, new String[][]{{"World", "https://feeds.a.dj.com/rss/RSSWorldNews.xml"}, {"Business", "https://feeds.a.dj.com/rss/WSJcomUSBusiness.xml"}, {"Markets", "https://feeds.a.dj.com/rss/RSSMarketsMain.xml"}, {"Tech", "https://feeds.a.dj.com/rss/RSSWSJD.xml"}, {"Opinion", "https://feeds.a.dj.com/rss/RSSOpinion.xml"}, {"Life", "https://feeds.a.dj.com/rss/RSSLifestyle.xml"}}),
        new Paper("latimes", "Los Angeles Times", "LA Times", "US", "latimes.com", 0xFF0F766E, false, new String[][]{{"World & Nation", "https://www.latimes.com/world-nation/rss2.0.xml"}, {"California", "https://www.latimes.com/california/rss2.0.xml"}, {"Business", "https://www.latimes.com/business/rss2.0.xml"}, {"Science", "https://www.latimes.com/science/rss2.0.xml"}, {"Sports", "https://www.latimes.com/sports/rss2.0.xml"}, {"Opinion", "https://www.latimes.com/opinion/rss2.0.xml"}}),
        new Paper("usatoday", "USA Today", "USA Today", "US", "usatoday.com", 0xFF2563EB, false, new String[][]{}),
        new Paper("bostonglobe", "The Boston Globe", "Boston Globe", "US", "bostonglobe.com", 0xFF1E40AF, false, new String[][]{}),
        new Paper("guardian", "The Guardian", "Guardian", "GB", "theguardian.com", 0xFF052962, true, new String[][]{{"Front page", "https://www.theguardian.com/uk/rss"}, {"World", "https://www.theguardian.com/world/rss"}, {"UK news", "https://www.theguardian.com/uk-news/rss"}, {"Business", "https://www.theguardian.com/uk/business/rss"}, {"Science", "https://www.theguardian.com/science/rss"}, {"Environment", "https://www.theguardian.com/uk/environment/rss"}, {"Technology", "https://www.theguardian.com/uk/technology/rss"}, {"Sport", "https://www.theguardian.com/uk/sport/rss"}, {"Opinion", "https://www.theguardian.com/uk/commentisfree/rss"}}),
        new Paper("telegraph_uk", "The Telegraph (UK)", "Telegraph UK", "GB", "telegraph.co.uk", 0xFF1E293B, false, new String[][]{{"News", "https://www.telegraph.co.uk/news/rss.xml"}, {"World", "https://www.telegraph.co.uk/world-news/rss.xml"}, {"Business", "https://www.telegraph.co.uk/business/rss.xml"}, {"Sport", "https://www.telegraph.co.uk/sport/rss.xml"}, {"Opinion", "https://www.telegraph.co.uk/opinion/rss.xml"}}),
        new Paper("independent", "The Independent", "Independent", "GB", "independent.co.uk", 0xFFDC2626, false, new String[][]{{"News", "https://www.independent.co.uk/news/rss"}, {"World", "https://www.independent.co.uk/news/world/rss"}, {"UK", "https://www.independent.co.uk/news/uk/rss"}, {"Business", "https://www.independent.co.uk/news/business/rss"}, {"Science", "https://www.independent.co.uk/news/science/rss"}, {"Sport", "https://www.independent.co.uk/sport/rss"}, {"Voices", "https://www.independent.co.uk/voices/rss"}}),
        new Paper("ft", "Financial Times", "Financial Times", "GB", "ft.com", 0xFFC2410C, false, new String[][]{{"Home", "https://www.ft.com/rss/home"}, {"World", "https://www.ft.com/world?format=rss"}, {"Companies", "https://www.ft.com/companies?format=rss"}, {"Markets", "https://www.ft.com/markets?format=rss"}, {"Opinion", "https://www.ft.com/opinion?format=rss"}}),
        new Paper("thetimes", "The Times (London)", "The Times", "GB", "thetimes.com", 0xFF000000, false, new String[][]{}),
        new Paper("irishtimes", "The Irish Times", "Irish Times", "IE", "irishtimes.com", 0xFF166534, false, new String[][]{}),
        new Paper("dawn", "Dawn", "Dawn", "PK", "dawn.com", 0xFF065F46, false, new String[][]{{"Home", "https://www.dawn.com/feeds/home"}, {"Pakistan", "https://www.dawn.com/feeds/pakistan"}, {"World", "https://www.dawn.com/feeds/world"}, {"Business", "https://www.dawn.com/feeds/business"}, {"Sport", "https://www.dawn.com/feeds/sport"}, {"Opinion", "https://www.dawn.com/feeds/opinion"}}),
        new Paper("dailystar_bd", "The Daily Star (Bangladesh)", "Daily Star BD", "BD", "thedailystar.net", 0xFFB91C1C, false, new String[][]{}),
        new Paper("kathmandupost", "The Kathmandu Post", "Kathmandu Post", "NP", "kathmandupost.com", 0xFF991B1B, false, new String[][]{}),
        new Paper("dailymirror_lk", "Daily Mirror (Sri Lanka)", "Daily Mirror LK", "LK", "dailymirror.lk", 0xFF7F1D1D, false, new String[][]{}),
        new Paper("straitstimes", "The Straits Times", "Straits Times", "SG", "straitstimes.com", 0xFF1D4ED8, false, new String[][]{{"Singapore", "https://www.straitstimes.com/news/singapore/rss.xml"}, {"Asia", "https://www.straitstimes.com/news/asia/rss.xml"}, {"World", "https://www.straitstimes.com/news/world/rss.xml"}, {"Business", "https://www.straitstimes.com/news/business/rss.xml"}, {"Sport", "https://www.straitstimes.com/news/sport/rss.xml"}, {"Opinion", "https://www.straitstimes.com/news/opinion/rss.xml"}}),
        new Paper("scmp", "South China Morning Post", "SCMP", "HK", "scmp.com", 0xFF0E7490, false, new String[][]{{"News", "https://www.scmp.com/rss/91/feed"}}),
        new Paper("japantimes", "The Japan Times", "Japan Times", "JP", "japantimes.co.jp", 0xFFBE123C, false, new String[][]{{"News", "https://www.japantimes.co.jp/feed/"}}),
        new Paper("chinadaily", "China Daily", "China Daily", "CN", "chinadaily.com.cn", 0xFFDC2626, false, new String[][]{{"China", "https://www.chinadaily.com.cn/rss/china_rss.xml"}, {"World", "https://www.chinadaily.com.cn/rss/world_rss.xml"}, {"Business", "https://www.chinadaily.com.cn/rss/bizchina_rss.xml"}}),
        new Paper("koreaherald", "The Korea Herald", "Korea Herald", "KR", "koreaherald.com", 0xFF1E3A8A, false, new String[][]{}),
        new Paper("inquirer", "Philippine Daily Inquirer", "Inquirer", "PH", "inquirer.net", 0xFF1D4ED8, false, new String[][]{{"News", "https://newsinfo.inquirer.net/feed"}, {"World", "https://globalnation.inquirer.net/feed"}}),
        new Paper("thestar_my", "The Star (Malaysia)", "The Star MY", "MY", "thestar.com.my", 0xFFB91C1C, false, new String[][]{}),
        new Paper("gulfnews", "Gulf News", "Gulf News", "AE", "gulfnews.com", 0xFF0F766E, false, new String[][]{}),
        new Paper("khaleej", "Khaleej Times", "Khaleej Times", "AE", "khaleejtimes.com", 0xFF334155, false, new String[][]{}),
        new Paper("timesofisrael", "The Times of Israel", "Times of Israel", "IL", "timesofisrael.com", 0xFF1E40AF, false, new String[][]{{"News", "https://www.timesofisrael.com/feed/"}}),
        new Paper("ahram", "Ahram Online", "Ahram", "EG", "english.ahram.org.eg", 0xFF92400E, false, new String[][]{}),
        new Paper("smh", "The Sydney Morning Herald", "Sydney Morning Herald", "AU", "smh.com.au", 0xFF0C4A6E, false, new String[][]{{"Top", "https://www.smh.com.au/rss/feed.xml"}, {"National", "https://www.smh.com.au/rss/national.xml"}, {"World", "https://www.smh.com.au/rss/world.xml"}, {"Business", "https://www.smh.com.au/rss/business.xml"}, {"Sport", "https://www.smh.com.au/rss/sport.xml"}}),
        new Paper("nzherald", "The New Zealand Herald", "NZ Herald", "NZ", "nzherald.co.nz", 0xFF111827, false, new String[][]{}),
        new Paper("globeandmail", "The Globe and Mail", "Globe and Mail", "CA", "theglobeandmail.com", 0xFF991B1B, false, new String[][]{{"Canada", "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/canada/"}, {"World", "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/world/"}, {"Business", "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/business/"}, {"Opinion", "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/opinion/"}, {"Sports", "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/sports/"}}),
        new Paper("torontostar", "Toronto Star", "Toronto Star", "CA", "thestar.com", 0xFF1D4ED8, false, new String[][]{}),
        new Paper("nationalpost", "National Post", "National Post", "CA", "nationalpost.com", 0xFF1F2937, false, new String[][]{{"News", "https://nationalpost.com/feed"}}),
        new Paper("mg_za", "Mail & Guardian", "Mail & Guardian", "ZA", "mg.co.za", 0xFFB91C1C, false, new String[][]{{"News", "https://mg.co.za/feed/"}}),
        new Paper("guardian_ng", "The Guardian (Nigeria)", "Guardian Nigeria", "NG", "guardian.ng", 0xFF14532D, false, new String[][]{{"News", "https://guardian.ng/feed/"}}),
        new Paper("punch", "Punch", "Punch", "NG", "punchng.com", 0xFFB91C1C, false, new String[][]{{"News", "https://punchng.com/feed/"}}),
        new Paper("nation_ke", "Daily Nation (Kenya)", "Daily Nation", "KE", "nation.africa", 0xFF0F172A, false, new String[][]{}),
        new Paper("moscowtimes", "The Moscow Times", "Moscow Times", "RU", "themoscowtimes.com", 0xFF1E3A8A, false, new String[][]{{"News", "https://www.themoscowtimes.com/rss/news"}}),
        new Paper("kyivindependent", "The Kyiv Independent", "Kyiv Independent", "UA", "kyivindependent.com", 0xFF1D4ED8, false, new String[][]{}),
        new Paper("local_de", "The Local (Germany)", "The Local DE", "DE", "thelocal.de", 0xFFB91C1C, false, new String[][]{}),
    };

    static Paper get(String id) {
        for (Paper p : ALL) if (p.id.equals(id)) return p;
        return null;
    }

    static String[] ids() {
        String[] out = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) out[i] = ALL[i].id;
        return out;
    }

    /** The country's flag, e.g. "IN" -> 🇮🇳 */
    static String flag(String cc) {
        if (cc == null || cc.length() != 2) return "\uD83D\uDCF0";
        int a = 0x1F1E6 + (Character.toUpperCase(cc.charAt(0)) - 'A');
        int b = 0x1F1E6 + (Character.toUpperCase(cc.charAt(1)) - 'A');
        return new String(Character.toChars(a)) + new String(Character.toChars(b));
    }

    static String countryName(String cc) {
        return new java.util.Locale("", cc).getDisplayCountry(java.util.Locale.ENGLISH);
    }
}
