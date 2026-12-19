'use strict';
/** Decides what is NOT wanted: politics (always), and optionally sports, films, business, crime, plus junk. */
const T = require('./topics');

const POL_STRONG = new RegExp("\\b(elections?|electoral|polls|exit polls?|bypolls?|by-polls?|poll results?|poll campaign|voters?|voting|votes?|vote bank|ballots?|evms?|manifesto|bjp|trinamool|tmc|cpi ?\\(m\\)|cpi-m|cpim|cpm|aap|shiv sena|ncp|rjd|jd ?\\(u\\)|jdu|bsp|dmk|aiadmk|ysrcp|tdp|brs|nda|upa|india bloc|lok sabha|rajya sabha|parliament|parliamentary|vidhan sabha|legislative assembly|assembly polls?|assembly elections?|assembly session|mlas?|mps|opposition|ruling party|party workers?|party leaders?|party chief|political|politics|politicians?|politically|governor's rule|president's rule|impeach\\w*|no-confidence|coalition|cabinet reshuffle|by-election|ticket to|joins? (?:the )?(?:bjp|tmc|congress|aap)|war|wars|ceasefire|sanctions?|tariffs?|airstrikes?|air strikes?|missile strikes?|geopolitic\\w*|diplomatic|diplomats?|bilateral|summit|treaty|army chief|border row|border dispute|infiltrat\\w*|waqf|caa|nrc|sir exercise|delimitation)\\b", 'i');
const BLAME = new RegExp("\\b(slams?|slammed|hits out|lashes out|blames?|blamed|accuses?|accused|alleges?|alleged|demands? (?:the )?resignation|demanded|opposition|ruling party|jibe|war of words|political)\\b", 'i');
const NOT_PARTY_CONGRESS = new RegExp("(astronautical|science|scientific|geological|world|international|medical|mathemati\\w*|physics|chemistry|botanical|zoological|space|annual|global) congress", 'i');
const CONGRESS = new RegExp("\\bcongress\\b", 'i');
const SPORTS = new RegExp("\\b(cricket\\w*|ipl|bcci|t20i?|odis?|test match|wickets?|innings|batsman|batter|bowler|football\\w*|fifa|isl|mohun bagan|east bengal fc|hockey|tennis|badminton|olympics?|olympian|world cup|kabaddi|chess|grandmaster|grand slam|tournament|semi-?finals?|quarter-?finals?|final match|kohli|rohit sharma|dhoni|bumrah|messi|ronaldo|goalkeeper|striker|match report|squad|series win|medal tally|athlete|sprinter|wrestl\\w*|boxing|formula 1|f1|grand prix|motogp)\\b", 'i');
const ENTERTAINMENT = new RegExp("\\b(bollywood|tollywood|kollywood|box office|actors?|actress\\w*|celebrit\\w*|web series|ott|trailer|teaser|bigg boss|movies?|biopic|new song|music video|album|singers?|rapper|filmmaker|film director|star kids?|wedding|grammys?|oscars?|emmys?|netflix|prime video|hotstar|jiocinema|zee5|tv show|serial|reality show|influencer|instagram post|viral video|fans|fashion|red carpet|shah rukh|salman khan|deepika|alia bhatt)\\b", 'i');
const BUSINESS = new RegExp("\\b(sensex|nifty|stock market|share market|stocks|share price|shares (?:rise|fall|jump|slip|surge|tank|rally)|ipo|mutual funds?|market cap|quarterly results|q[1-4] results|net profit|profit|revenue|earnings|dividend|gold (?:price|rate)|silver (?:price|rate)|petrol price|diesel price|rupee|forex|crypto\\w*|bitcoin|funding round|raises \\$|valuation|layoffs?|price in india|launched in india|launch date|smartphones?|discount|buy now|unboxing|review:|specifications|specs)\\b", 'i');
const CRIME_CS = new RegExp("\\b(SC|HC|FIR|NIA|ED)\\b", '');
const CRIME = new RegExp("\\b(murder\\w*|rape[sd]?|raping|molest\\w*|sexual assault|kidnap\\w*|abduct\\w*|robbery|robbed|loot(?:ed|ing)?|dacoity|stabbed|shot dead|gunned down|lynch\\w*|terror\\w*|militants?|maoists?|naxal\\w*|police encounter|scam|fraud|extortion|brib\\w*|ed raids?|cbi|drugs? (?:seized|haul)|smuggl\\w*|arrested|arrests|under arrest|absconding|chargesheet|police custody|court|bail|verdict|high court|supreme court|convict\\w*|sentenced|jail|prison|accused|gang|goons|crime|criminal)\\b", 'i');
const JUNK = new RegExp("\\b(horoscope|rashifal|zodiac|astrolog\\w*|tarot|lottery|lucky (?:number|colou?r)|numerology|vastu|live updates?|live blog|live:|opinion|editorial|op-ed|sponsored|advertorial|brand ?connect|partner content|quiz|wordle|crossword|recipe|photos:|in pics|watch:|weather today|rain alert|aqi today)\\b", 'i');

const POL_SOFT = [
  [/\bPMs?\b/, /\b(prime minister|modi)\b/i],
  [/\bCMs?\b/, /\b(chief minister|mamata|didi)\b/i],
  [/\b(minister|ministers|ministry|mos)\b/i],
  [/\b(rahul gandhi|sonia gandhi|priyanka gandhi|amit shah|kejriwal|yogi adityanath|suvendu|abhishek banerjee|nitish kumar|stalin|owaisi|trump|biden|putin|zelensky|netanyahu|xi jinping|kamala harris|shehbaz|munir)\b/i],
  [/\b(government|govt|union government|central government|state government|administration)\b/i],
  [/\b(slams?|slammed|hits out|lashes out|blames?|blamed|accuses?|accused|alleges?|alleged|demands? resignation|resigns?|resigned|resignation|protests?|protesters?|rally|rallies|dharna|row|controversy|spat|war of words|jibe|attacks? (?:the )?(?:centre|govt|government|state)|questions? (?:the )?(?:centre|govt|government))\b/i],
  [/\b(congratulates?|congratulated|hails?|hailed|lauds?|lauded|praises?|praised|greets?|felicitates?)\b/i],
  [/\b(governor|president murmu|droupadi murmu|vice president|speaker)\b/i],
  [/\b(bill|ordinance|policy|scheme|yojana|budget|announces? (?:ex gratia|compensation)|ex gratia)\b/i],
];

function strongPolitics(s) {
  if (POL_STRONG.test(s)) return true;
  const t = s.replace(new RegExp(NOT_PARTY_CONGRESS.source, 'gi'), ' ');
  return CONGRESS.test(t);
}

function softPolitics(s) {
  let n = 0;
  for (const group of POL_SOFT) if (group.some((re) => re.test(s))) n++;
  return n;
}

class Filter {
  constructor(o = {}) {
    this.blockSports = o.blockSports !== false;
    this.blockEntertainment = o.blockEntertainment !== false;
    this.blockBusiness = o.blockBusiness !== false;
    this.blockCrime = o.blockCrime !== false;
    this.extra = [];
    this.setExtraWords(o.extraWords || '');
  }

  setExtraWords(words) {
    this.extra = [];
    for (let w of (words || '').split(/[,;\n]/)) {
      w = w.trim();
      if (w.length < 2) continue;
      this.extra.push(new RegExp('\\b' + w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '\\b', 'i'));
    }
  }

  blockReason(title, desc) {
    const t = title || '', d = desc || '';
    if (JUNK.test(t)) return 'junk';
    if (strongPolitics(t)) return 'politics';
    if (softPolitics(t) >= 2) return 'politics';
    if (T.hits(POL_STRONG, d) >= 2) return 'politics';
    if (this.blockSports && SPORTS.test(t)) return 'sports';
    if (this.blockEntertainment && ENTERTAINMENT.test(t)) return 'entertainment';
    if (this.blockBusiness && BUSINESS.test(t)) return 'business';
    if (this.blockCrime && (CRIME_CS.test(t) || CRIME.test(t))) return 'crime';
    for (const p of this.extra) if (p.test(t) || p.test(d)) return 'your blocked word';
    return null;
  }

  sentenceOk(s) {
    if (strongPolitics(s)) return false;
    if (softPolitics(s) >= 2) return false;
    if (BLAME.test(s)) return false;
    if (this.blockSports && T.hits(SPORTS, s) >= 2) return false;
    if (this.blockEntertainment && T.hits(ENTERTAINMENT, s) >= 2) return false;
    for (const p of this.extra) if (p.test(s)) return false;
    return true;
  }
}

const STOP = new Set(('the a an and or of to in on at for from by with as is are was were be been has have had '
  + 'its it this that these those after before over under into amid says said say new news report '
  + 'reports latest today know what why how who will can could may more than about up out off his her '
  + 'their they them he she we you your our not no all one two three first last').split(' '));

/** Different words newspapers use for the same thing. */
const SYNONYMS = { quake: 'earthquake', tremor: 'earthquake', killed: 'dead', died: 'dead', death: 'dead', die: 'dead',
  injured: 'hurt', injurie: 'hurt', blaze: 'fire', derailed: 'derail', derailment: 'derail', collapsed: 'collapse',
  collapses: 'collapse', caves: 'collapse', launched: 'launch', launche: 'launch', lift: 'launch', liftoff: 'launch',
  spot: 'find', spots: 'find', found: 'find', finds: 'find', discover: 'find', discovered: 'find', discovers: 'find' };

function words(s) {
  const out = new Set();
  if (!s) return out;
  for (let w of s.toLowerCase().split(/[^a-z0-9ऀ-෿]+/)) {
    if (w.length < 3 || STOP.has(w)) continue;
    if (w.endsWith('s') && w.length > 4) w = w.slice(0, -1);
    out.add(SYNONYMS[w] || w);
  }
  return out;
}

const GENERIC = new Set(["bridge", "building", "flyover", "tunnel", "dam", "road", "highway", "train", "trains", "bus", "car", "truck", "boat", "plane", "flight", "river", "rain", "heavy", "people", "person", "dead", "death", "deaths", "killed", "kill", "injured", "hurt", "toll", "rescue", "rescued", "collapse", "collapsed", "collapses", "fire", "blaze", "flood", "flooding", "earthquake", "quake", "landslide", "cyclone", "storm", "accident", "crash", "derail", "derailed", "nine", "eight", "seven", "six", "five", "four", "three", "two", "ten", "dozen", "several", "many", "india", "indian", "state", "city", "town", "village", "district", "police", "officials", "official", "govt", "government", "year", "old", "new", "day", "week", "morning", "night", "evening", "today", "yesterday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "monday", "least", "plunge", "plunged", "vehicle", "vehicles", "water", "near", "after", "amid"]);

/** A headline's words and its names and places (capitalised words like Vadodara, Bihar, ISRO). */
/** A common word that says nothing about which story it is. */
function plain(w) { return STOP.has(w) || GENERIC.has(w); }

function names(title) {
  const out = new Set();
  let first = true;
  for (const t of String(title || '').split(/[^A-Za-z0-9\u0900-\u0DFF]+/)) {
    if (!t) continue;
    const cap = /^[A-Z]/.test(t);
    if (first) { first = false; if (t !== t.toUpperCase() || t.length < 3) continue; }
    if (!cap) continue;
    let w = t.toLowerCase();
    if (w.length < 3 || STOP.has(w) || GENERIC.has(w)) continue;
    if (w.endsWith('s') && w.length > 4) w = w.slice(0, -1);
    if (!GENERIC.has(w)) out.add(w);
  }
  return out;
}
const sig = (title) => ({ words: words(title), names: names(title) });
function namesAgree(a, b) {
  if (!a.names.size || !b.names.size) return true;
  for (const w of a.names) if (b.names.has(w) || b.words.has(w)) return true;
  for (const w of b.names) if (a.words.has(w)) return true;
  return false;
}
const similarSig = (a, b) => namesAgree(a, b) && similar(a.words, b.words);

/** Looser than similarSig(): groups different outlets' headlines of ONE story; they must share a name or place. */
function sameStory(sa, sb) {
  if (!namesAgree(sa, sb)) return false;
  const a = sa.words, b = sb.words;
  if (similar(a, b)) return true;
  let common = 0, distinct = 0;
  for (const w of a) { if (!b.has(w)) continue; common++; if (!GENERIC.has(w) && !/^\d+$/.test(w)) distinct++; }
  const min = Math.min(a.size, b.size);
  return min > 0 && distinct >= 1 && common >= 3 && common >= min * 0.5;
}

function similar(a, b) {
  if (!a.size || !b.size) return false;
  let common = 0;
  for (const w of a) if (b.has(w)) common++;
  const min = Math.min(a.size, b.size);
  const jac = common / (a.size + b.size - common);
  const contain = common / min;
  return jac >= 0.5 || (min >= 4 && contain >= 0.7) || (min >= 3 && common >= 3 && contain >= 0.75);
}

module.exports = { Filter, strongPolitics, softPolitics, words, similar, sameStory, sig, similarSig, plain };
