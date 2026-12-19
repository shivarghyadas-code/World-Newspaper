'use strict';
/** Every newspaper the app can bring in (made from papers.json by tools/gen_papers.py - edit that file, not this one). */
const PAPERS = [
 {
  "id": "toi",
  "name": "The Times of India",
  "short": "Times of India",
  "cc": "IN",
  "domain": "timesofindia.indiatimes.com",
  "color": "#B91C1C",
  "on": true,
  "sections": [
   [
    "Top stories",
    "https://timesofindia.indiatimes.com/rssfeedstopstories.cms"
   ],
   [
    "India",
    "https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms"
   ],
   [
    "World",
    "https://timesofindia.indiatimes.com/rssfeeds/296589292.cms"
   ],
   [
    "Business",
    "https://timesofindia.indiatimes.com/rssfeeds/1898055.cms"
   ],
   [
    "Sports",
    "https://timesofindia.indiatimes.com/rssfeeds/4719148.cms"
   ],
   [
    "Science",
    "https://timesofindia.indiatimes.com/rssfeeds/-2128672765.cms"
   ],
   [
    "Tech",
    "https://timesofindia.indiatimes.com/rssfeeds/66949542.cms"
   ],
   [
    "Kolkata",
    "https://timesofindia.indiatimes.com/rssfeeds/-2128830821.cms"
   ],
   [
    "Education",
    "https://timesofindia.indiatimes.com/rssfeeds/913168846.cms"
   ]
  ]
 },
 {
  "id": "hindu",
  "name": "The Hindu",
  "short": "The Hindu",
  "cc": "IN",
  "domain": "thehindu.com",
  "color": "#1E3A8A",
  "on": true,
  "sections": [
   [
    "Front page",
    "https://www.thehindu.com/feeder/default.rss"
   ],
   [
    "National",
    "https://www.thehindu.com/news/national/feeder/default.rss"
   ],
   [
    "International",
    "https://www.thehindu.com/news/international/feeder/default.rss"
   ],
   [
    "Business",
    "https://www.thehindu.com/business/feeder/default.rss"
   ],
   [
    "Sport",
    "https://www.thehindu.com/sport/feeder/default.rss"
   ],
   [
    "Sci-Tech",
    "https://www.thehindu.com/sci-tech/feeder/default.rss"
   ],
   [
    "Editorial",
    "https://www.thehindu.com/opinion/editorial/feeder/default.rss"
   ],
   [
    "Kolkata",
    "https://www.thehindu.com/news/cities/kolkata/feeder/default.rss"
   ],
   [
    "Education",
    "https://www.thehindu.com/education/feeder/default.rss"
   ]
  ]
 },
 {
  "id": "ie",
  "name": "The Indian Express",
  "short": "Indian Express",
  "cc": "IN",
  "domain": "indianexpress.com",
  "color": "#C2410C",
  "on": true,
  "sections": [
   [
    "Front page",
    "https://indianexpress.com/feed/"
   ],
   [
    "India",
    "https://indianexpress.com/section/india/feed/"
   ],
   [
    "World",
    "https://indianexpress.com/section/world/feed/"
   ],
   [
    "Business",
    "https://indianexpress.com/section/business/feed/"
   ],
   [
    "Sports",
    "https://indianexpress.com/section/sports/feed/"
   ],
   [
    "Technology",
    "https://indianexpress.com/section/technology/feed/"
   ],
   [
    "Explained",
    "https://indianexpress.com/section/explained/feed/"
   ],
   [
    "Editorials",
    "https://indianexpress.com/section/opinion/editorials/feed/"
   ],
   [
    "Kolkata",
    "https://indianexpress.com/section/cities/kolkata/feed/"
   ]
  ]
 },
 {
  "id": "telegraph_in",
  "name": "The Telegraph (India)",
  "short": "Telegraph India",
  "cc": "IN",
  "domain": "telegraphindia.com",
  "color": "#0F172A",
  "on": true,
  "sections": []
 },
 {
  "id": "ht",
  "name": "Hindustan Times",
  "short": "Hindustan Times",
  "cc": "IN",
  "domain": "hindustantimes.com",
  "color": "#0369A1",
  "on": false,
  "sections": [
   [
    "Top news",
    "https://www.hindustantimes.com/feeds/rss/topnews/rssfeed.xml"
   ],
   [
    "India",
    "https://www.hindustantimes.com/feeds/rss/india-news/rssfeed.xml"
   ],
   [
    "World",
    "https://www.hindustantimes.com/feeds/rss/world-news/rssfeed.xml"
   ],
   [
    "Business",
    "https://www.hindustantimes.com/feeds/rss/business/rssfeed.xml"
   ],
   [
    "Sports",
    "https://www.hindustantimes.com/feeds/rss/sports/rssfeed.xml"
   ],
   [
    "Science",
    "https://www.hindustantimes.com/feeds/rss/science/rssfeed.xml"
   ],
   [
    "Kolkata",
    "https://www.hindustantimes.com/feeds/rss/cities/kolkata-news/rssfeed.xml"
   ],
   [
    "Opinion",
    "https://www.hindustantimes.com/feeds/rss/opinion/rssfeed.xml"
   ]
  ]
 },
 {
  "id": "statesman",
  "name": "The Statesman",
  "short": "Statesman",
  "cc": "IN",
  "domain": "thestatesman.com",
  "color": "#7C2D12",
  "on": false,
  "sections": []
 },
 {
  "id": "et",
  "name": "The Economic Times",
  "short": "Economic Times",
  "cc": "IN",
  "domain": "economictimes.indiatimes.com",
  "color": "#9A3412",
  "on": false,
  "sections": [
   [
    "Top stories",
    "https://economictimes.indiatimes.com/rssfeedstopstories.cms"
   ],
   [
    "Economy",
    "https://economictimes.indiatimes.com/news/economy/rssfeeds/1373380680.cms"
   ],
   [
    "Markets",
    "https://economictimes.indiatimes.com/markets/rssfeeds/1977021501.cms"
   ],
   [
    "Tech",
    "https://economictimes.indiatimes.com/tech/rssfeeds/13357270.cms"
   ]
  ]
 },
 {
  "id": "mint",
  "name": "Mint",
  "short": "Mint",
  "cc": "IN",
  "domain": "livemint.com",
  "color": "#EA580C",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.livemint.com/rss/news"
   ],
   [
    "Markets",
    "https://www.livemint.com/rss/markets"
   ],
   [
    "Companies",
    "https://www.livemint.com/rss/companies"
   ],
   [
    "Technology",
    "https://www.livemint.com/rss/technology"
   ],
   [
    "Opinion",
    "https://www.livemint.com/rss/opinion"
   ]
  ]
 },
 {
  "id": "deccan",
  "name": "Deccan Herald",
  "short": "Deccan Herald",
  "cc": "IN",
  "domain": "deccanherald.com",
  "color": "#15803D",
  "on": false,
  "sections": []
 },
 {
  "id": "tribune",
  "name": "The Tribune",
  "short": "Tribune",
  "cc": "IN",
  "domain": "tribuneindia.com",
  "color": "#1D4ED8",
  "on": false,
  "sections": []
 },
 {
  "id": "bs",
  "name": "Business Standard",
  "short": "Business Standard",
  "cc": "IN",
  "domain": "business-standard.com",
  "color": "#B45309",
  "on": false,
  "sections": []
 },
 {
  "id": "nyt",
  "name": "The New York Times",
  "short": "New York Times",
  "cc": "US",
  "domain": "nytimes.com",
  "color": "#111827",
  "on": true,
  "sections": [
   [
    "Front page",
    "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml"
   ],
   [
    "World",
    "https://rss.nytimes.com/services/xml/rss/nyt/World.xml"
   ],
   [
    "U.S.",
    "https://rss.nytimes.com/services/xml/rss/nyt/US.xml"
   ],
   [
    "Business",
    "https://rss.nytimes.com/services/xml/rss/nyt/Business.xml"
   ],
   [
    "Technology",
    "https://rss.nytimes.com/services/xml/rss/nyt/Technology.xml"
   ],
   [
    "Science",
    "https://rss.nytimes.com/services/xml/rss/nyt/Science.xml"
   ],
   [
    "Health",
    "https://rss.nytimes.com/services/xml/rss/nyt/Health.xml"
   ],
   [
    "Sports",
    "https://rss.nytimes.com/services/xml/rss/nyt/Sports.xml"
   ],
   [
    "Opinion",
    "https://rss.nytimes.com/services/xml/rss/nyt/Opinion.xml"
   ]
  ]
 },
 {
  "id": "wapo",
  "name": "The Washington Post",
  "short": "Washington Post",
  "cc": "US",
  "domain": "washingtonpost.com",
  "color": "#1F2937",
  "on": false,
  "sections": [
   [
    "World",
    "https://feeds.washingtonpost.com/rss/world"
   ],
   [
    "National",
    "https://feeds.washingtonpost.com/rss/national"
   ],
   [
    "Business",
    "https://feeds.washingtonpost.com/rss/business"
   ],
   [
    "Sports",
    "https://feeds.washingtonpost.com/rss/sports"
   ],
   [
    "Opinions",
    "https://feeds.washingtonpost.com/rss/opinions"
   ]
  ]
 },
 {
  "id": "wsj",
  "name": "The Wall Street Journal",
  "short": "Wall Street Journal",
  "cc": "US",
  "domain": "wsj.com",
  "color": "#374151",
  "on": false,
  "sections": [
   [
    "World",
    "https://feeds.a.dj.com/rss/RSSWorldNews.xml"
   ],
   [
    "Business",
    "https://feeds.a.dj.com/rss/WSJcomUSBusiness.xml"
   ],
   [
    "Markets",
    "https://feeds.a.dj.com/rss/RSSMarketsMain.xml"
   ],
   [
    "Tech",
    "https://feeds.a.dj.com/rss/RSSWSJD.xml"
   ],
   [
    "Opinion",
    "https://feeds.a.dj.com/rss/RSSOpinion.xml"
   ],
   [
    "Life",
    "https://feeds.a.dj.com/rss/RSSLifestyle.xml"
   ]
  ]
 },
 {
  "id": "latimes",
  "name": "Los Angeles Times",
  "short": "LA Times",
  "cc": "US",
  "domain": "latimes.com",
  "color": "#0F766E",
  "on": false,
  "sections": [
   [
    "World & Nation",
    "https://www.latimes.com/world-nation/rss2.0.xml"
   ],
   [
    "California",
    "https://www.latimes.com/california/rss2.0.xml"
   ],
   [
    "Business",
    "https://www.latimes.com/business/rss2.0.xml"
   ],
   [
    "Science",
    "https://www.latimes.com/science/rss2.0.xml"
   ],
   [
    "Sports",
    "https://www.latimes.com/sports/rss2.0.xml"
   ],
   [
    "Opinion",
    "https://www.latimes.com/opinion/rss2.0.xml"
   ]
  ]
 },
 {
  "id": "usatoday",
  "name": "USA Today",
  "short": "USA Today",
  "cc": "US",
  "domain": "usatoday.com",
  "color": "#2563EB",
  "on": false,
  "sections": []
 },
 {
  "id": "bostonglobe",
  "name": "The Boston Globe",
  "short": "Boston Globe",
  "cc": "US",
  "domain": "bostonglobe.com",
  "color": "#1E40AF",
  "on": false,
  "sections": []
 },
 {
  "id": "guardian",
  "name": "The Guardian",
  "short": "Guardian",
  "cc": "GB",
  "domain": "theguardian.com",
  "color": "#052962",
  "on": true,
  "sections": [
   [
    "Front page",
    "https://www.theguardian.com/uk/rss"
   ],
   [
    "World",
    "https://www.theguardian.com/world/rss"
   ],
   [
    "UK news",
    "https://www.theguardian.com/uk-news/rss"
   ],
   [
    "Business",
    "https://www.theguardian.com/uk/business/rss"
   ],
   [
    "Science",
    "https://www.theguardian.com/science/rss"
   ],
   [
    "Environment",
    "https://www.theguardian.com/uk/environment/rss"
   ],
   [
    "Technology",
    "https://www.theguardian.com/uk/technology/rss"
   ],
   [
    "Sport",
    "https://www.theguardian.com/uk/sport/rss"
   ],
   [
    "Opinion",
    "https://www.theguardian.com/uk/commentisfree/rss"
   ]
  ]
 },
 {
  "id": "telegraph_uk",
  "name": "The Telegraph (UK)",
  "short": "Telegraph UK",
  "cc": "GB",
  "domain": "telegraph.co.uk",
  "color": "#1E293B",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.telegraph.co.uk/news/rss.xml"
   ],
   [
    "World",
    "https://www.telegraph.co.uk/world-news/rss.xml"
   ],
   [
    "Business",
    "https://www.telegraph.co.uk/business/rss.xml"
   ],
   [
    "Sport",
    "https://www.telegraph.co.uk/sport/rss.xml"
   ],
   [
    "Opinion",
    "https://www.telegraph.co.uk/opinion/rss.xml"
   ]
  ]
 },
 {
  "id": "independent",
  "name": "The Independent",
  "short": "Independent",
  "cc": "GB",
  "domain": "independent.co.uk",
  "color": "#DC2626",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.independent.co.uk/news/rss"
   ],
   [
    "World",
    "https://www.independent.co.uk/news/world/rss"
   ],
   [
    "UK",
    "https://www.independent.co.uk/news/uk/rss"
   ],
   [
    "Business",
    "https://www.independent.co.uk/news/business/rss"
   ],
   [
    "Science",
    "https://www.independent.co.uk/news/science/rss"
   ],
   [
    "Sport",
    "https://www.independent.co.uk/sport/rss"
   ],
   [
    "Voices",
    "https://www.independent.co.uk/voices/rss"
   ]
  ]
 },
 {
  "id": "ft",
  "name": "Financial Times",
  "short": "Financial Times",
  "cc": "GB",
  "domain": "ft.com",
  "color": "#C2410C",
  "on": false,
  "sections": [
   [
    "Home",
    "https://www.ft.com/rss/home"
   ],
   [
    "World",
    "https://www.ft.com/world?format=rss"
   ],
   [
    "Companies",
    "https://www.ft.com/companies?format=rss"
   ],
   [
    "Markets",
    "https://www.ft.com/markets?format=rss"
   ],
   [
    "Opinion",
    "https://www.ft.com/opinion?format=rss"
   ]
  ]
 },
 {
  "id": "thetimes",
  "name": "The Times (London)",
  "short": "The Times",
  "cc": "GB",
  "domain": "thetimes.com",
  "color": "#000000",
  "on": false,
  "sections": []
 },
 {
  "id": "irishtimes",
  "name": "The Irish Times",
  "short": "Irish Times",
  "cc": "IE",
  "domain": "irishtimes.com",
  "color": "#166534",
  "on": false,
  "sections": []
 },
 {
  "id": "dawn",
  "name": "Dawn",
  "short": "Dawn",
  "cc": "PK",
  "domain": "dawn.com",
  "color": "#065F46",
  "on": false,
  "sections": [
   [
    "Home",
    "https://www.dawn.com/feeds/home"
   ],
   [
    "Pakistan",
    "https://www.dawn.com/feeds/pakistan"
   ],
   [
    "World",
    "https://www.dawn.com/feeds/world"
   ],
   [
    "Business",
    "https://www.dawn.com/feeds/business"
   ],
   [
    "Sport",
    "https://www.dawn.com/feeds/sport"
   ],
   [
    "Opinion",
    "https://www.dawn.com/feeds/opinion"
   ]
  ]
 },
 {
  "id": "dailystar_bd",
  "name": "The Daily Star (Bangladesh)",
  "short": "Daily Star BD",
  "cc": "BD",
  "domain": "thedailystar.net",
  "color": "#B91C1C",
  "on": false,
  "sections": []
 },
 {
  "id": "kathmandupost",
  "name": "The Kathmandu Post",
  "short": "Kathmandu Post",
  "cc": "NP",
  "domain": "kathmandupost.com",
  "color": "#991B1B",
  "on": false,
  "sections": []
 },
 {
  "id": "dailymirror_lk",
  "name": "Daily Mirror (Sri Lanka)",
  "short": "Daily Mirror LK",
  "cc": "LK",
  "domain": "dailymirror.lk",
  "color": "#7F1D1D",
  "on": false,
  "sections": []
 },
 {
  "id": "straitstimes",
  "name": "The Straits Times",
  "short": "Straits Times",
  "cc": "SG",
  "domain": "straitstimes.com",
  "color": "#1D4ED8",
  "on": false,
  "sections": [
   [
    "Singapore",
    "https://www.straitstimes.com/news/singapore/rss.xml"
   ],
   [
    "Asia",
    "https://www.straitstimes.com/news/asia/rss.xml"
   ],
   [
    "World",
    "https://www.straitstimes.com/news/world/rss.xml"
   ],
   [
    "Business",
    "https://www.straitstimes.com/news/business/rss.xml"
   ],
   [
    "Sport",
    "https://www.straitstimes.com/news/sport/rss.xml"
   ],
   [
    "Opinion",
    "https://www.straitstimes.com/news/opinion/rss.xml"
   ]
  ]
 },
 {
  "id": "scmp",
  "name": "South China Morning Post",
  "short": "SCMP",
  "cc": "HK",
  "domain": "scmp.com",
  "color": "#0E7490",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.scmp.com/rss/91/feed"
   ]
  ]
 },
 {
  "id": "japantimes",
  "name": "The Japan Times",
  "short": "Japan Times",
  "cc": "JP",
  "domain": "japantimes.co.jp",
  "color": "#BE123C",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.japantimes.co.jp/feed/"
   ]
  ]
 },
 {
  "id": "chinadaily",
  "name": "China Daily",
  "short": "China Daily",
  "cc": "CN",
  "domain": "chinadaily.com.cn",
  "color": "#DC2626",
  "on": false,
  "sections": [
   [
    "China",
    "https://www.chinadaily.com.cn/rss/china_rss.xml"
   ],
   [
    "World",
    "https://www.chinadaily.com.cn/rss/world_rss.xml"
   ],
   [
    "Business",
    "https://www.chinadaily.com.cn/rss/bizchina_rss.xml"
   ]
  ]
 },
 {
  "id": "koreaherald",
  "name": "The Korea Herald",
  "short": "Korea Herald",
  "cc": "KR",
  "domain": "koreaherald.com",
  "color": "#1E3A8A",
  "on": false,
  "sections": []
 },
 {
  "id": "inquirer",
  "name": "Philippine Daily Inquirer",
  "short": "Inquirer",
  "cc": "PH",
  "domain": "inquirer.net",
  "color": "#1D4ED8",
  "on": false,
  "sections": [
   [
    "News",
    "https://newsinfo.inquirer.net/feed"
   ],
   [
    "World",
    "https://globalnation.inquirer.net/feed"
   ]
  ]
 },
 {
  "id": "thestar_my",
  "name": "The Star (Malaysia)",
  "short": "The Star MY",
  "cc": "MY",
  "domain": "thestar.com.my",
  "color": "#B91C1C",
  "on": false,
  "sections": []
 },
 {
  "id": "gulfnews",
  "name": "Gulf News",
  "short": "Gulf News",
  "cc": "AE",
  "domain": "gulfnews.com",
  "color": "#0F766E",
  "on": false,
  "sections": []
 },
 {
  "id": "khaleej",
  "name": "Khaleej Times",
  "short": "Khaleej Times",
  "cc": "AE",
  "domain": "khaleejtimes.com",
  "color": "#334155",
  "on": false,
  "sections": []
 },
 {
  "id": "timesofisrael",
  "name": "The Times of Israel",
  "short": "Times of Israel",
  "cc": "IL",
  "domain": "timesofisrael.com",
  "color": "#1E40AF",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.timesofisrael.com/feed/"
   ]
  ]
 },
 {
  "id": "ahram",
  "name": "Ahram Online",
  "short": "Ahram",
  "cc": "EG",
  "domain": "english.ahram.org.eg",
  "color": "#92400E",
  "on": false,
  "sections": []
 },
 {
  "id": "smh",
  "name": "The Sydney Morning Herald",
  "short": "Sydney Morning Herald",
  "cc": "AU",
  "domain": "smh.com.au",
  "color": "#0C4A6E",
  "on": false,
  "sections": [
   [
    "Top",
    "https://www.smh.com.au/rss/feed.xml"
   ],
   [
    "National",
    "https://www.smh.com.au/rss/national.xml"
   ],
   [
    "World",
    "https://www.smh.com.au/rss/world.xml"
   ],
   [
    "Business",
    "https://www.smh.com.au/rss/business.xml"
   ],
   [
    "Sport",
    "https://www.smh.com.au/rss/sport.xml"
   ]
  ]
 },
 {
  "id": "nzherald",
  "name": "The New Zealand Herald",
  "short": "NZ Herald",
  "cc": "NZ",
  "domain": "nzherald.co.nz",
  "color": "#111827",
  "on": false,
  "sections": []
 },
 {
  "id": "globeandmail",
  "name": "The Globe and Mail",
  "short": "Globe and Mail",
  "cc": "CA",
  "domain": "theglobeandmail.com",
  "color": "#991B1B",
  "on": false,
  "sections": [
   [
    "Canada",
    "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/canada/"
   ],
   [
    "World",
    "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/world/"
   ],
   [
    "Business",
    "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/business/"
   ],
   [
    "Opinion",
    "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/opinion/"
   ],
   [
    "Sports",
    "https://www.theglobeandmail.com/arc/outboundfeeds/rss/category/sports/"
   ]
  ]
 },
 {
  "id": "torontostar",
  "name": "Toronto Star",
  "short": "Toronto Star",
  "cc": "CA",
  "domain": "thestar.com",
  "color": "#1D4ED8",
  "on": false,
  "sections": []
 },
 {
  "id": "nationalpost",
  "name": "National Post",
  "short": "National Post",
  "cc": "CA",
  "domain": "nationalpost.com",
  "color": "#1F2937",
  "on": false,
  "sections": [
   [
    "News",
    "https://nationalpost.com/feed"
   ]
  ]
 },
 {
  "id": "mg_za",
  "name": "Mail & Guardian",
  "short": "Mail & Guardian",
  "cc": "ZA",
  "domain": "mg.co.za",
  "color": "#B91C1C",
  "on": false,
  "sections": [
   [
    "News",
    "https://mg.co.za/feed/"
   ]
  ]
 },
 {
  "id": "guardian_ng",
  "name": "The Guardian (Nigeria)",
  "short": "Guardian Nigeria",
  "cc": "NG",
  "domain": "guardian.ng",
  "color": "#14532D",
  "on": false,
  "sections": [
   [
    "News",
    "https://guardian.ng/feed/"
   ]
  ]
 },
 {
  "id": "punch",
  "name": "Punch",
  "short": "Punch",
  "cc": "NG",
  "domain": "punchng.com",
  "color": "#B91C1C",
  "on": false,
  "sections": [
   [
    "News",
    "https://punchng.com/feed/"
   ]
  ]
 },
 {
  "id": "nation_ke",
  "name": "Daily Nation (Kenya)",
  "short": "Daily Nation",
  "cc": "KE",
  "domain": "nation.africa",
  "color": "#0F172A",
  "on": false,
  "sections": []
 },
 {
  "id": "moscowtimes",
  "name": "The Moscow Times",
  "short": "Moscow Times",
  "cc": "RU",
  "domain": "themoscowtimes.com",
  "color": "#1E3A8A",
  "on": false,
  "sections": [
   [
    "News",
    "https://www.themoscowtimes.com/rss/news"
   ]
  ]
 },
 {
  "id": "kyivindependent",
  "name": "The Kyiv Independent",
  "short": "Kyiv Independent",
  "cc": "UA",
  "domain": "kyivindependent.com",
  "color": "#1D4ED8",
  "on": false,
  "sections": []
 },
 {
  "id": "local_de",
  "name": "The Local (Germany)",
  "short": "The Local DE",
  "cc": "DE",
  "domain": "thelocal.de",
  "color": "#B91C1C",
  "on": false,
  "sections": []
 }
];

function paper(id) { return PAPERS.find((p) => p.id === id) || null; }

function flag(cc) {
  if (!cc || cc.length !== 2) return '\u{1F4F0}';
  const A = 0x1F1E6;
  return String.fromCodePoint(A + cc.toUpperCase().charCodeAt(0) - 65, A + cc.toUpperCase().charCodeAt(1) - 65);
}

module.exports = { PAPERS, paper, flag };
