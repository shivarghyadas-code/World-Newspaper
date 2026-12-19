'use strict';
/** The kinds of news the app collects, and where it looks for each kind (same as the phone app). */

const SPACE = 'space', SCIENCE = 'science', TECH = 'tech', NATURE = 'nature', INCIDENT = 'incident', SPORTS = 'sports', HEALTH = 'health', MINE = 'mine';
/** Your own research (🔎); never part of the daily collection, so it is not in ALL. */
const RESEARCH = 'research';
const ALL = [SPACE, SCIENCE, TECH, NATURE, INCIDENT, SPORTS, HEALTH, MINE];
// kinds of news that are switched on with the turned-round switches in Settings (on = saved)
const FILMS = 'films', BUSINESS = 'business', CRIME = 'crime', KOLKATA = 'kolkata';
/** Every topic that can be collected and shown in the ☰ menu (when its switch is on). */
const COLLECT = [SPACE, SCIENCE, TECH, NATURE, INCIDENT, KOLKATA, SPORTS, HEALTH, FILMS, BUSINESS, CRIME, MINE];

/** Is a topic switched on? films, business, crime and Kolkata use the turned-round switches (on = saved). */
function topicOn(get, id) {
  switch (id) {
    case FILMS: return !get('b_ent');
    case BUSINESS: return !get('b_biz');
    case CRIME: return !get('b_crime');
    case KOLKATA: return !!get('bengal');
    case RESEARCH: return true;
    default: return !!get('topic_' + id);
  }
}

const NAME = {
  space: 'Space & ISRO/NASA', science: 'Science & discoveries', tech: 'Technology & inventions',
  nature: 'Environment & nature', incident: 'Incidents & disasters', sports: 'Sports', health: 'Health & medical research', mine: 'My topics', research: 'My research',
  films: 'Films & celebrities', business: 'Share market & business', crime: 'Crime & court cases', kolkata: 'Kolkata & West Bengal',
};
const SHORT = { space: 'Space', science: 'Science', tech: 'Tech', nature: 'Nature', incident: 'Incidents', sports: 'Sports', health: 'Health', mine: 'My topics', research: 'Research',
  films: 'Films', business: 'Business', crime: 'Crime', kolkata: 'Kolkata' };
const EMOJI = { space: '\u{1F680}', science: '\u{1F52C}', tech: '⚙️', nature: '\u{1F33F}', incident: '\u26A0\uFE0F', sports: '\u{1F3CF}', health: '\u{1FA7A}', mine: '⭐', research: '\u{1F50E}',
  films: '\u{1F3AC}', business: '\u{1F4C8}', crime: '\u{1F694}', kolkata: '\u{1F3D9}\uFE0F' };
const COLOR = { space: '#4F46E5', science: '#0284C7', tech: '#7C3AED', nature: '#16A34A', incident: '#DC2626', sports: '#0891B2', health: '#DB2777', mine: '#EA580C', research: '#0D9488',
  films: '#C026D3', business: '#059669', crime: '#9F1239', kolkata: '#B45309' };

const defaultOn = (id) => id !== HEALTH;

/** Google News search with no date limit (for research). */
function gnewsAny(q) {
  return 'https://news.google.com/rss/search?q=' + encodeURIComponent(q) + '&hl=en-IN&gl=IN&ceid=IN:en';
}

function gnews(q) {
  return 'https://news.google.com/rss/search?q=' + encodeURIComponent(q + ' when:2d') + '&hl=en-IN&gl=IN&ceid=IN:en';
}
const g = (topic, q) => ({ name: 'Google News', url: gnews(q), topic, google: true });
const f = (name, url, topic) => ({ name, url, topic, google: false });

function myQuery(words) {
  if (!words) return '';
  const parts = [];
  for (let w of words.split(/[,;\n]/)) {
    w = w.trim().replace(/"/g, '');
    if (!w) continue;
    parts.push(w.includes(' ') ? '"' + w + '"' : w);
  }
  return parts.join(' OR ');
}

function sources(topic, bengal, myWords) {
  const s = [];
  switch (topic) {
    case SPACE:
      s.push(g(SPACE, 'ISRO OR Chandrayaan OR Gaganyaan OR "Aditya-L1" OR Shukrayaan OR NISAR OR PSLV OR LVM3'));
      s.push(g(SPACE, 'NASA OR "space mission" OR telescope OR asteroid OR exoplanet OR astronauts'));
      s.push(f('NASA', 'https://www.nasa.gov/news-release/feed/', SPACE));
      s.push(f('Space.com', 'https://www.space.com/feeds/all', SPACE));
      break;
    case SCIENCE:
      s.push(g(SCIENCE, '"scientists discover" OR "study finds" OR "researchers found" OR "new study"'));
      s.push(g(SCIENCE, 'IIT researchers OR IISc OR "Indian scientists" OR CSIR discovery'));
      s.push(f('ScienceDaily', 'https://www.sciencedaily.com/rss/top/science.xml', SCIENCE));
      s.push(f('Phys.org', 'https://phys.org/rss-feed/', SCIENCE));
      s.push(f('The Hindu', 'https://www.thehindu.com/sci-tech/science/feeder/default.rss', SCIENCE));
      break;
    case TECH:
      s.push(g(TECH, 'DRDO successfully OR "flight test" OR "test-fired" OR indigenous technology'));
      s.push(g(TECH, 'breakthrough technology OR invention OR "quantum computer" OR "new battery" OR robot research'));
      s.push(f('TechXplore', 'https://techxplore.com/rss-feed/', TECH));
      break;
    case NATURE:
      s.push(g(NATURE, '"new species" OR wildlife OR glacier OR biodiversity OR "climate change" study'));
      s.push(g(NATURE, 'Sundarbans OR "tiger census" OR "forest cover" OR "Western Ghats" OR mangroves'));
      s.push(f('ScienceDaily', 'https://www.sciencedaily.com/rss/earth_climate.xml', NATURE));
      break;
    case INCIDENT:
      s.push(g(INCIDENT, '"bridge collapse" OR "bridge collapsed" OR "building collapse" OR "tunnel collapse" OR "dam breach"'));
      s.push(g(INCIDENT, '"train accident" OR derailment OR derailed OR "plane crash" OR "bus accident" OR "boat capsized"'));
      s.push(g(INCIDENT, 'earthquake OR landslide OR flood OR cyclone OR cloudburst OR avalanche'));
      s.push(g(INCIDENT, 'fire OR explosion OR "gas leak" OR stampede dead OR killed OR injured'));
      break;
    case KOLKATA:
      s.push(g(KOLKATA, 'Kolkata OR "West Bengal" collapse OR fire OR accident OR derailed OR flood'));
      s.push(g(KOLKATA, 'Kolkata OR Howrah OR Siliguri OR Durgapur OR Darjeeling fire OR accident OR collapse OR landslide'));
      break;
    case FILMS:
      s.push(g(FILMS, 'Bollywood OR Tollywood OR "box office" OR film OR movie release OR actor OR actress'));
      s.push(g(FILMS, '"National Film Awards" OR Oscars OR "film festival" OR celebrity OR "web series"'));
      break;
    case BUSINESS:
      s.push(g(BUSINESS, 'Sensex OR Nifty OR "share market" OR "stock market" OR RBI OR rupee'));
      s.push(g(BUSINESS, '"launched in India" OR smartphone launch OR startup OR company results OR price cut'));
      break;
    case CRIME:
      s.push(g(CRIME, '"Supreme Court" OR "High Court" verdict OR judgment OR ruling'));
      s.push(g(CRIME, 'arrested OR police OR CBI OR "cyber fraud" OR scam OR murder case'));
      break;
    case HEALTH:
      s.push(g(HEALTH, '"medical research" OR "new treatment" OR ICMR study OR "clinical trial" results'));
      s.push(f('ScienceDaily', 'https://www.sciencedaily.com/rss/health_medicine.xml', HEALTH));
      break;
    case SPORTS:
      s.push(g(SPORTS, 'India cricket OR "Team India" OR BCCI OR IPL OR "Ranji Trophy" OR WPL'));
      s.push(g(SPORTS, 'football OR ISL OR "Mohun Bagan" OR "East Bengal" OR FIFA OR "Champions League"'));
      s.push(g(SPORTS, 'Olympics OR athletics OR badminton OR hockey OR chess OR tennis OR wrestling India'));
      break;
    case MINE: {
      const q = myQuery(myWords);
      if (q) s.push(g(MINE, q));
      break;
    }
    default: break;
  }
  return s;
}

const KW_SPACE = new RegExp("\\b(isro|nasa|esa|jaxa|spacex|chandrayaan|gaganyaan|aditya-?l1|mangalyaan|shukrayaan|nisar|pslv|gslv|lvm3|sslv|rocket|satellites?|orbit\\w*|moon|lunar|mars|martian|jupiter|saturn|venus|mercury|uranus|neptune|pluto|comets?|asteroids?|meteor\\w*|galax\\w*|stars?|stellar|telescopes?|astronauts?|cosmonauts?|cosmic|cosmos|universe|black holes?|exoplanets?|planets?|planetary|solar|sun's|sunspots?|eclipse|nebula|supernova|spacecraft|space station|iss|spacewalk|launch pad|sriharikota|hubble|webb|jwst|astronom\\w*|astrophysic\\w*)\\b", 'i');
const KW_NATURE = new RegExp("\\b(climate|glaciers?|species|wildlife|forests?|oceans?|seas?|corals?|biodiversity|tigers?|elephants?|leopards?|rhinos?|birds?|whales?|dolphins?|sharks?|insects?|bees|pollution|emissions?|carbon|greenhouse|rainforests?|extinct\\w*|ecosystems?|mangroves?|sundarbans|wetlands?|rivers?|himalaya\\w*|monsoon|ice sheets?|arctic|antarctic\\w*|permafrost|environment\\w*|plants?|trees?|soil|drought)\\b", 'i');
const KW_TECH = new RegExp("\\b(ai|artificial intelligence|machine learning|robots?|robotic\\w*|quantum|chips?|semiconductors?|batter(?:y|ies)|drdo|missiles?|drones?|computers?|computing|software|algorithm\\w*|6g|5g|engineer\\w*|inventions?|invented|devices?|lasers?|3d print\\w*|sensors?|electric vehicles?|ev|hydrogen|solar cells?|nuclear reactor|fusion|supercomputer|microchip|transistor\\w*|wearable|prototype)\\b", 'i');
const KW_HEALTH = new RegExp("\\b(vaccines?|cancer|tumou?rs?|disease\\w*|medical|medicine|health|treatment|therapy|virus\\w*|bacteri\\w*|infection\\w*|brain|heart|diabetes|patients?|clinical|hospital|doctors?|antibiotic\\w*|genes?|genetic\\w*|dna|protein\\w*|cells?|alzheimer\\w*|dementia|obesity|sleep)\\b", 'i');
const KW_SCIENCE = new RegExp("\\b(scientists?|researchers?|study|studies|research|discover\\w*|physic\\w*|chemi\\w*|biolog\\w*|fossils?|dinosaurs?|archaeolog\\w*|ancient|molecules?|atoms?|particles?|quantum|experiment\\w*|evolution|mathemati\\w*|iit|iisc|csir)\\b", 'i');
const KW_INCIDENT = new RegExp("\\b(collaps\\w*|caves? in|caved in|derail\\w*|crash\\w*|earthquakes?|quakes?|tremors?|landslides?|landslips?|floods?|flooding|flooded|cyclones?|cloudbursts?|avalanches?|tsunami|volcan\\w*|eruptions?|fires?|blaze|explosions?|exploded?|blasts?|gas leak|stampede|accidents?|capsiz\\w*|sank|sinks|drown\\w*|mishaps?|tragedy|disasters?|storms?|lightning|heatwaves?|cold wave|rescue\\w*|trapped|killed|dead|deaths?|injured|casualties|toll|caught fire|burnt|gutted)\\b", 'i');
/** Kolkata and West Bengal places, for filing local stories under the Kolkata topic. */
const KW_BENGAL = /\b(kolkata|calcutta|west bengal|bengal's|howrah|hooghly|sealdah|salt lake|bidhannagar|new town|durgapur|asansol|siliguri|darjeeling|kalimpong|jalpaiguri|cooch behar|malda|murshidabad|nadia|krishnanagar|burdwan|bardhaman|bankura|purulia|midnapore|medinipur|digha|haldia|sundarbans|barrackpore|dum dum|kharagpur|bolpur|santiniketan)\b/i;
const INDIA = new RegExp("\\b(india\\w*|isro|iit\\w*|iisc|drdo|csir|kolkata|bengal|delhi|mumbai|chennai|bengaluru|hyderabad|odisha|assam|bihar|kerala|himachal|uttarakhand|sikkim)\\b", 'i');

function hits(re, text) {
  if (!text) return 0;
  const m = text.match(new RegExp(re.source, re.flags.replace('g', '') + 'g'));
  return m ? m.length : 0;
}

function classify(title, desc, fallback) {
  const ids = [SPACE, NATURE, TECH, HEALTH, SCIENCE];
  const ps = [KW_SPACE, KW_NATURE, KW_TECH, KW_HEALTH, KW_SCIENCE];
  let best = fallback, bestScore = 0;
  for (let i = 0; i < ids.length; i++) {
    let sc = hits(ps[i], title) * 3 + Math.min(4, hits(ps[i], desc));
    if (ids[i] === SCIENCE) sc -= 1;
    if (sc > bestScore) { bestScore = sc; best = ids[i]; }
  }
  return bestScore >= 3 ? best : fallback;
}

// ------------------------------------------------------------------ the newspapers (World Newspaper)
// In this app the "topic" of a saved article is the newspaper it came from (its id in papers.js).
const P = require('./papers');
const OLD_ALL = ALL.slice(), OLD_COLLECT = COLLECT.slice();
ALL.length = 0; COLLECT.length = 0;
for (const p of P.PAPERS) {
  ALL.push(p.id); COLLECT.push(p.id);
  NAME[p.id] = p.name; SHORT[p.id] = p.short; EMOJI[p.id] = P.flag(p.cc); COLOR[p.id] = p.color;
}
const isPaper = (id) => !!P.paper(id);
const oldDefaultOn = defaultOn;
function paperDefaultOn(id) { const p = P.paper(id); return p ? !!p.on : oldDefaultOn(id); }

/** Google News list of everything one newspaper published in the last day (when its own feeds can't be read). */
function paperSearch(p) {
  let hl = 'en-US', gl = 'US';
  if (p.cc === 'IN') { hl = 'en-IN'; gl = 'IN'; } else if (p.cc === 'GB') { hl = 'en-GB'; gl = 'GB'; }
  else if (p.cc === 'AU') { hl = 'en-AU'; gl = 'AU'; } else if (p.cc === 'CA') { hl = 'en-CA'; gl = 'CA'; }
  return 'https://news.google.com/rss/search?q=' + encodeURIComponent('site:' + p.domain + ' when:1d') + '&hl=' + hl + '&gl=' + gl + '&ceid=' + gl + ':' + hl.slice(0, 2);
}

module.exports = {
  OLD_ALL, OLD_COLLECT, isPaper, paperSearch,
  SPACE, SCIENCE, TECH, NATURE, INCIDENT, SPORTS, HEALTH, MINE, RESEARCH, ALL, NAME, SHORT, EMOJI, COLOR, defaultOn: paperDefaultOn,
  FILMS, BUSINESS, CRIME, KOLKATA, COLLECT, topicOn, KW_BENGAL,
  gnews, gnewsAny, myQuery, sources, hits, classify, KW_SPACE, KW_NATURE, KW_TECH, KW_HEALTH, KW_SCIENCE, KW_INCIDENT, INDIA,
};
